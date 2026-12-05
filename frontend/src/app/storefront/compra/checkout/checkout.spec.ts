import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { CheckoutDTO, CotacaoFrete, METODO_PAGAMENTO, MODALIDADE_ENTREGA } from '../../../core/models/compra.model';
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

describe('Checkout', () => {
  let fixture: ComponentFixture<Checkout>;
  const confirmarPedido = vi.fn();
  const esquecer = vi.fn();
  const eu = vi.fn();
  const iniciarCheckoutPro = vi.fn();
  const pagarComBrick = vi.fn();
  const criarBrick = vi.fn(async (_tipo: string, _id: string, _configuracao: object) => ({
    unmount: vi.fn(),
  }));

  beforeEach(() => {
    vi.resetAllMocks();
    eu.mockReturnValue(of({ email: 'cliente@example.test' }));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { eu } },
        { provide: CarrinhoService, useValue: { reservar: () => of(null), esquecer } },
        { provide: CheckoutService, useValue: { confirmar: confirmarPedido } },
        { provide: ContaPedidoService, useValue: { iniciarCheckoutPro, pagarComBrick } },
        { provide: EnderecoClienteService, useValue: { listar: () => of([]) } },
        {
          provide: MercadoPagoSdkService,
          useValue: { carregar: async () => ({ bricks: () => ({ create: criarBrick }) }) },
        },
      ],
    });
    fixture = TestBed.createComponent(Checkout);
    fixture.detectChanges();
    const checkout = fixture.componentInstance;
    checkout.idEndereco.set(1);
    checkout.cotacoes.set([FRETE]);
    checkout.modalidade.set(FRETE.modalidade.id);
    checkout.metodo.set(METODO_PAGAMENTO.PIX);
    fixture.detectChanges();
  });

  it('cria um único pedido e mostra o Brick no resumo antes de navegar na aprovação', async () => {
    const resposta = new Subject<Pick<Pedido, 'id' | 'valorTotal' | 'parcelas'>>();
    confirmarPedido.mockReturnValue(resposta);
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const botao: HTMLButtonElement = fixture.nativeElement.querySelector('aside button.pagar');
    expect(botao.textContent).toContain('Continuar para o pagamento');
    botao.click();
    botao.click();
    expect(confirmarPedido).toHaveBeenCalledExactlyOnceWith({
      idEndereco: 1,
      idModalidadeEntrega: MODALIDADE_ENTREGA.PADRAO,
      codigoServicoTransportadora: null,
      idMetodoPagamento: METODO_PAGAMENTO.PIX,
      parcelas: null,
    } satisfies CheckoutDTO);
    expect(criarBrick).not.toHaveBeenCalled();
    expect(esquecer).not.toHaveBeenCalled();
    expect(navegar).not.toHaveBeenCalled();

    resposta.next({ id: 27, valorTotal: 100, parcelas: 1 });
    resposta.complete();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(esquecer).toHaveBeenCalledTimes(1);
    expect(iniciarCheckoutPro).not.toHaveBeenCalled();
    expect(navegar).not.toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('aside + app-pagamento-brick')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('aside button.pagar')).toBeNull();
    expect(fixture.nativeElement.querySelector('.mbar')).toBeNull();
    expect(criarBrick).toHaveBeenCalledExactlyOnceWith('payment', 'pagamento-brick-27',
      expect.objectContaining({
        initialization: { amount: 100, payer: { email: 'cliente@example.test' } },
      }),
    );
    const { callbacks } = criarBrick.mock.calls[0][2] as {
      callbacks: { onSubmit(dados: { formData: { payment_method_id: string } }): Promise<void> };
    };
    pagarComBrick.mockReturnValue(of({ status: { nome: 'APROVADO' } }));
    await callbacks.onSubmit({ formData: { payment_method_id: 'pix' } });
    expect(navegar).toHaveBeenCalledExactlyOnceWith(['/pedido-confirmado', 27]);
  });

  it('permite repetir a criação do pedido quando o checkout falha', () => {
    confirmarPedido.mockReturnValue(throwError(() => new Error('Falha no checkout')));
    const botao: HTMLButtonElement = fixture.nativeElement.querySelector('aside button.pagar');
    botao.click();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent)
      .toContain('Não foi possível confirmar o pedido.');
    expect(botao.disabled).toBe(false);
    expect(criarBrick).not.toHaveBeenCalled();
    expect(esquecer).not.toHaveBeenCalled();
    botao.click();
    expect(confirmarPedido).toHaveBeenCalledTimes(2);
  });
});
