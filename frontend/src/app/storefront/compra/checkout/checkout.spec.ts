import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { EMPTY, Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import {
  CheckoutDTO,
  CotacaoFrete,
  METODO_PAGAMENTO,
  MODALIDADE_ENTREGA,
} from '../../../core/models/compra.model';
import { Pedido } from '../../../core/models/pedido.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { ClienteService } from '../../../core/services/cliente.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { CheckoutService } from '../../../core/services/checkout.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { ContaService } from '../../../core/services/conta.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { Checkout } from './checkout';

const FRETE: CotacaoFrete = {
  modalidade: { id: MODALIDADE_ENTREGA.PADRAO, nome: 'PADRAO' },
  origemCalculo: { id: 1, nome: 'FIXO' },
  transportadora: null,
  codigoServicoTransportadora: null,
  custo: 10,
  prazoDias: 2,
};

const ENDERECO = { id: 1, cep: '89223-005', numero: '277' };
const PEDIDO = { id: 27, numero: '2026-0027', valorTotal: 483.55, parcelas: 1, enderecoEntrega: ENDERECO };
const PIX = { metodo: 'PIX', documentoPagador: '12345678909' };

describe('Checkout', () => {
  let fixture: ComponentFixture<Checkout>;
  let pagina: HTMLElement;
  const confirmarPedido = vi.fn();
  const esquecer = vi.fn();
  const pagarCheckout = vi.fn();

  beforeEach(() => {
    vi.resetAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ClienteService,
          useValue: { perfil: () => of({ tipoPessoa: { id: 1 }, documento: PIX.documentoPagador, telefone: '11900000000' }) },
        },
        { provide: CarrinhoService, useValue: { reservar: () => of(null), esquecer } },
        { provide: CheckoutService, useValue: { confirmar: confirmarPedido } },
        { provide: ContaPedidoService, useValue: { pagarCheckout } },
        { provide: ContaService, useValue: { cartoes: () => of([]) } },
        { provide: EnderecoClienteService, useValue: { listar: () => EMPTY } },
      ],
    });
    fixture = TestBed.createComponent(Checkout);
    pagina = fixture.nativeElement;
    const checkout = fixture.componentInstance;
    checkout.idEndereco.set(1);
    checkout.enderecos.set([{
      ...ENDERECO,
      apelido: null,
      logradouro: 'Rua de Teste',
      complemento: null,
      bairro: 'Centro',
      principal: true,
      municipio: {
        id: 1,
        nome: 'Joinville',
        codigoIbge: 4209102,
        estado: { id: 1, nome: 'Santa Catarina', sigla: 'SC', codigoIbge: 42 },
      },
    }]);
    checkout.cotacoes.set([FRETE]);
    checkout.modalidade.set(FRETE.modalidade.id);
    checkout.metodo.set(METODO_PAGAMENTO.PIX);
    fixture.detectChanges();
  });

  function botaoPagar(): HTMLButtonElement {
    return pagina.querySelector('aside button.pagar')!;
  }

  it('cria o pedido só no Pagar, esquece o carrinho após a criação e envia o Pix ao checkout de pagamento', async () => {
    const resposta = new Subject<Pick<Pedido, 'id' | 'numero' | 'valorTotal' | 'parcelas'>>();
    confirmarPedido.mockReturnValue(resposta);
    pagarCheckout.mockReturnValue(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    expect(botaoPagar().textContent).toContain('Pagar R$');
    expect(pagina.querySelector('.mbar button')?.textContent).toContain('Pagar R$');
    expect(pagina.textContent).toContain('Total no Pix');
    expect(confirmarPedido).not.toHaveBeenCalled();
    expect(pagarCheckout).not.toHaveBeenCalled();

    botaoPagar().click();
    botaoPagar().click();
    await vi.waitFor(() =>
      expect(confirmarPedido).toHaveBeenCalledExactlyOnceWith({
        idEndereco: 1,
        idModalidadeEntrega: MODALIDADE_ENTREGA.PADRAO,
        codigoServicoTransportadora: null,
        idMetodoPagamento: METODO_PAGAMENTO.PIX,
        parcelas: null,
      } satisfies CheckoutDTO),
    );
    expect(esquecer).not.toHaveBeenCalled();
    expect(pagarCheckout).not.toHaveBeenCalled();

    resposta.next(PEDIDO);
    resposta.complete();
    await vi.waitFor(() =>
      expect(navegar).toHaveBeenCalledExactlyOnceWith(['/pedido-confirmado', 27]),
    );
    expect(esquecer).toHaveBeenCalledTimes(1);
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(27, PIX);
  });

  it('libera os rádios antes de criar o pedido e reaproveita o pedido em nova tentativa', async () => {
    confirmarPedido.mockReturnValue(of(PEDIDO));
    pagarCheckout
      .mockReturnValueOnce(throwError(() => new Error('Falha no pagamento')))
      .mockReturnValueOnce(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const radios = Array.from(pagina.querySelectorAll<HTMLInputElement>('input[name="pg"]'));
    expect(radios.every((radio) => !radio.disabled)).toBe(true);
    expect(radios).toHaveLength(2);
    radios[0].click();
    fixture.detectChanges();
    expect(pagina.textContent).toContain('Número do cartão');
    radios[1].click();
    fixture.detectChanges();
    expect(pagina.textContent).toContain('Total no Pix');
    expect(confirmarPedido).not.toHaveBeenCalled();

    botaoPagar().click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(TestBed.inject(AvisoService).mensagem()).toBe(
        'Não foi possível concluir o pagamento. Tente novamente.',
      );
    });
    expect(radios.every((radio) => radio.disabled)).toBe(true);
    expect(pagina.textContent).toContain('Forma de pagamento do pedido #2026-0027');
    expect(pagina.querySelector('app-formulario-pagamento a')?.getAttribute('href')).toBe(
      '/conta/pedidos',
    );

    botaoPagar().click();
    await vi.waitFor(() =>
      expect(navegar).toHaveBeenCalledExactlyOnceWith(['/pedido-confirmado', 27]),
    );
    expect(confirmarPedido).toHaveBeenCalledTimes(1);
    expect(esquecer).toHaveBeenCalledTimes(1);
    expect(pagarCheckout.mock.calls).toEqual([
      [27, PIX],
      [27, PIX],
    ]);
  });

  it('envia as mesmas parcelas escolhidas no checkout para a criação do pedido e para o pagamento', async () => {
    fixture.componentInstance.carrinho.set({
      token: 'carrinho-teste',
      status: { id: 1, nome: 'RESERVADO' },
      itens: [],
      subtotal: 3990,
      total: 3990,
      desconto: 0,
      promocoes: 0,
      cupom: null,
      avisos: [],
    });
    pagina.querySelector<HTMLInputElement>('input[name="pg"]')!.click();
    fixture.detectChanges();
    for (const [id, valor] of [
      ['nome-cartao', 'Cliente Teste'],
      ['numero-cartao', '4111111111111111'],
      ['validade-cartao', '0599'],
      ['cvv-cartao', '123'],
    ]) {
      const campo = pagina.querySelector<HTMLInputElement>('#' + id)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
    }
    const select = pagina.querySelector<HTMLSelectElement>('#parc')!;
    expect(select.value).toBe('12');
    select.value = '6';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    confirmarPedido.mockReturnValue(of({ ...PEDIDO, valorTotal: 4000, parcelas: 6 }));
    pagarCheckout.mockReturnValue(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    botaoPagar().click();
    await vi.waitFor(() => expect(navegar).toHaveBeenCalledTimes(1));
    expect(confirmarPedido).toHaveBeenCalledExactlyOnceWith(
      expect.objectContaining({ parcelas: 6 }),
    );
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(
      27,
      expect.objectContaining({
        metodo: 'CARTAO_CREDITO',
        parcelas: 6,
        titular: { cpf: '12345678909', cep: '89223005', numeroEndereco: '277', telefone: '11900000000' },
      }),
    );
  });

  it('permite repetir a criação quando o checkout falha e mantém o carrinho', async () => {
    confirmarPedido.mockReturnValue(throwError(() => new Error('Falha no checkout')));
    const botao = botaoPagar();
    botao.click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(TestBed.inject(AvisoService).mensagem()).toBe('Não foi possível confirmar o pedido.');
      expect(TestBed.inject(AvisoService).tipo()).toBe('erro');
      expect(botao.disabled).toBe(false);
    });

    expect(pagarCheckout).not.toHaveBeenCalled();
    expect(esquecer).not.toHaveBeenCalled();
    botao.click();
    await vi.waitFor(() => expect(confirmarPedido).toHaveBeenCalledTimes(2));
  });
});
