import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import {
  CheckoutDTO,
  CotacaoFrete,
  METODO_PAGAMENTO,
  MODALIDADE_ENTREGA,
} from '../../../core/models/compra.model';
import { Pedido } from '../../../core/models/pedido.model';
import { AuthService } from '../../../core/services/auth.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { CheckoutService } from '../../../core/services/checkout.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { MercadoPagoSdkService } from '../../../core/services/mercado-pago-sdk.service';
import { Checkout } from './checkout';

const FRETE: CotacaoFrete = {
  modalidade: { id: MODALIDADE_ENTREGA.PADRAO, nome: 'PADRAO' },
  origemCalculo: { id: 1, nome: 'FIXO' },
  transportadora: null,
  codigoServicoTransportadora: null,
  custo: 10,
  prazoDias: 2,
};

const EMAIL = 'cliente@example.test';
const PEDIDO = { id: 27, numero: '2026-0027', valorTotal: 483.55, parcelas: 1 };
const PIX = { paymentMethodId: 'pix', payer: { email: EMAIL } };

describe('Checkout', () => {
  let fixture: ComponentFixture<Checkout>;
  let pagina: HTMLElement;
  const confirmarPedido = vi.fn();
  const esquecer = vi.fn();
  const pagarComBrick = vi.fn();
  const carregarSdk = vi.fn();
  const criarCampo = vi.fn((tipo: string) => {
    const campo = {
      mount: vi.fn(),
      unmount: vi.fn(),
      on: vi.fn((_evento: string, callback: (dados: { bin: string }) => void) => {
        if (tipo === 'cardNumber') callback({ bin: '41111111' });
      }),
    };
    campo.mount.mockReturnValue(campo);
    return campo;
  });

  beforeEach(() => {
    vi.resetAllMocks();
    carregarSdk.mockResolvedValue({
      fields: { create: criarCampo, createCardToken: async () => ({ id: 'token-teste' }) },
      getPaymentMethods: async () => ({
        results: [{ id: 'visa', payment_type_id: 'credit_card', additional_info_needed: [] }],
      }),
    });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { eu: () => of({ email: EMAIL }) } },
        { provide: CarrinhoService, useValue: { reservar: () => of(null), esquecer } },
        { provide: CheckoutService, useValue: { confirmar: confirmarPedido } },
        { provide: ContaPedidoService, useValue: { pagarComBrick } },
        { provide: EnderecoClienteService, useValue: { listar: () => of([]) } },
        { provide: MercadoPagoSdkService, useValue: { carregar: carregarSdk } },
      ],
    });
    fixture = TestBed.createComponent(Checkout);
    pagina = fixture.nativeElement;
    const checkout = fixture.componentInstance;
    checkout.idEndereco.set(1);
    checkout.cotacoes.set([FRETE]);
    checkout.modalidade.set(FRETE.modalidade.id);
    checkout.metodo.set(METODO_PAGAMENTO.PIX);
    fixture.detectChanges();
  });

  function botaoPagar(): HTMLButtonElement {
    return pagina.querySelector('aside button.pagar')!;
  }

  it('cria o pedido só no Pagar, esquece o carrinho após a criação e paga o Pix sem token', async () => {
    const resposta = new Subject<Pick<Pedido, 'id' | 'numero' | 'valorTotal' | 'parcelas'>>();
    confirmarPedido.mockReturnValue(resposta);
    pagarComBrick.mockReturnValue(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    expect(botaoPagar().textContent).toContain('Pagar R$');
    expect(pagina.querySelector('.mbar button')?.textContent).toContain('Pagar R$');
    expect(pagina.textContent).toContain('Total no Pix');
    expect(confirmarPedido).not.toHaveBeenCalled();
    expect(pagarComBrick).not.toHaveBeenCalled();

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
    expect(pagarComBrick).not.toHaveBeenCalled();

    resposta.next(PEDIDO);
    resposta.complete();
    await vi.waitFor(() =>
      expect(navegar).toHaveBeenCalledExactlyOnceWith(['/pedido-confirmado', 27]),
    );
    expect(esquecer).toHaveBeenCalledTimes(1);
    expect(pagarComBrick).toHaveBeenCalledExactlyOnceWith(27, PIX);
    expect(carregarSdk).not.toHaveBeenCalled();
  });

  it('libera os rádios antes de criar o pedido e reaproveita o pedido em nova tentativa', async () => {
    confirmarPedido.mockReturnValue(of(PEDIDO));
    pagarComBrick
      .mockReturnValueOnce(throwError(() => new Error('Falha no pagamento')))
      .mockReturnValueOnce(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const radios = Array.from(pagina.querySelectorAll<HTMLInputElement>('input[name="pg"]'));
    expect(radios.every((radio) => !radio.disabled)).toBe(true);
    radios[2].click();
    fixture.detectChanges();
    expect(pagina.textContent).toContain('Boleto de');
    radios[1].click();
    fixture.detectChanges();
    expect(pagina.textContent).toContain('Total no Pix');
    expect(confirmarPedido).not.toHaveBeenCalled();

    botaoPagar().click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain('Tente novamente');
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
    expect(pagarComBrick.mock.calls).toEqual([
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
    await vi.waitFor(() => expect(criarCampo).toHaveBeenCalledTimes(3));
    for (const [id, valor] of [
      ['nome-cartao', 'Cliente Teste'],
      ['cpf-cartao', '000.000.000-00'],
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
    pagarComBrick.mockReturnValue(of({ status: { nome: 'APROVADO' } }));
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    botaoPagar().click();
    await vi.waitFor(() => expect(navegar).toHaveBeenCalledTimes(1));
    expect(confirmarPedido).toHaveBeenCalledExactlyOnceWith(
      expect.objectContaining({ parcelas: 6 }),
    );
    expect(pagarComBrick).toHaveBeenCalledExactlyOnceWith(
      27,
      expect.objectContaining({ installments: 6 }),
    );
  });

  it('permite repetir a criação quando o checkout falha e mantém o carrinho', async () => {
    confirmarPedido.mockReturnValue(throwError(() => new Error('Falha no checkout')));
    const botao = botaoPagar();
    botao.click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain(
        'Não foi possível confirmar o pedido.',
      );
      expect(botao.disabled).toBe(false);
    });

    expect(pagarComBrick).not.toHaveBeenCalled();
    expect(esquecer).not.toHaveBeenCalled();
    botao.click();
    await vi.waitFor(() => expect(confirmarPedido).toHaveBeenCalledTimes(2));
  });
});
