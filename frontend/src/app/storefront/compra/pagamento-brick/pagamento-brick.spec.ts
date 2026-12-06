import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { MercadoPagoSdkService } from '../../../core/services/mercado-pago-sdk.service';
import { PagamentoBrick } from './pagamento-brick';

const EMAIL = 'cliente@example.test';
const CARTAO = {
  token: 'token-teste',
  payment_method_id: 'visa',
  issuer_id: 25,
  installments: 3,
  transaction_amount: 99,
  payer: { email: EMAIL, identification: { type: 'CPF', number: '00000000000' } },
};

describe('PagamentoBrick', () => {
  const unmountPagamento = vi.fn();
  const unmountStatus = vi.fn();
  const criar = vi.fn(async (tipo: string, _id: string, configuracao: object) => {
    (configuracao as { callbacks: { onReady(): void } }).callbacks.onReady();
    return { unmount: tipo === 'payment' ? unmountPagamento : unmountStatus };
  });
  const pagar = vi.fn();
  const sincronizar = vi.fn();
  let fixture: ComponentFixture<PagamentoBrick>;

  beforeEach(() => {
    vi.clearAllMocks();
    pagar.mockReset();
    sincronizar.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: MercadoPagoSdkService, useValue: { carregar: async () => ({ bricks: () => ({ create: criar }) }) } },
        { provide: ContaPedidoService, useValue: { pagarComBrick: pagar, sincronizarPagamento: sincronizar } },
      ],
    });
    fixture = TestBed.createComponent(PagamentoBrick);
  });

  afterEach(() => vi.useRealTimers());

  async function montar(metodo: number) {
    fixture.componentRef.setInput('idPedido', 42);
    fixture.componentRef.setInput('total', 250);
    fixture.componentRef.setInput('metodo', metodo);
    fixture.componentRef.setInput('parcelas', 3);
    fixture.componentRef.setInput('email', EMAIL);
    fixture.detectChanges();
    await fixture.whenStable();
    return (criar.mock.calls[0][2] as {
      callbacks: {
        onSubmit(dados: { formData: Pick<typeof CARTAO, 'payment_method_id'> & Partial<typeof CARTAO> }): Promise<void>;
      };
    }).callbacks;
  }

  it.each([
    [METODO_PAGAMENTO.CARTAO, { creditCard: 'all', maxInstallments: 3 }],
    [METODO_PAGAMENTO.PIX, { bankTransfer: ['pix'] }],
    [METODO_PAGAMENTO.BOLETO, { ticket: 'all' }],
  ])('inicializa o Brick restrito ao método %s', async (metodo, paymentMethods) => {
    await montar(metodo);
    expect(criar).toHaveBeenCalledExactlyOnceWith('payment', 'pagamento-brick-42',
      expect.objectContaining({
        initialization: { amount: 250, payer: { email: EMAIL } },
        customization: {
          paymentMethods,
          visual: { style: { theme: 'dark', customVariables: expect.any(Object) } },
        },
      }),
    );
  });

  it('mostra a recusa, permite outro cartão no mesmo Brick e emite a aprovação', async () => {
    const { onSubmit } = await montar(METODO_PAGAMENTO.CARTAO);
    const aprovado = vi.fn();
    fixture.componentInstance.aprovado.subscribe(aprovado);
    pagar.mockReturnValueOnce(of({
      status: { nome: 'RECUSADO' }, detalheStatus: 'cc_rejected_insufficient_amount',
    })).mockReturnValueOnce(of({ status: { nome: 'APROVADO' } }));

    await onSubmit({ formData: CARTAO });
    fixture.detectChanges();
    expect(pagar).toHaveBeenCalledExactlyOnceWith(42, {
      token: CARTAO.token,
      paymentMethodId: 'visa',
      issuerId: '25',
      installments: 3,
      payer: CARTAO.payer,
    });
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('sem limite suficiente');
    expect(aprovado).not.toHaveBeenCalled();

    await onSubmit({ formData: { ...CARTAO, token: 'outro-token' } });
    expect(criar).toHaveBeenCalledTimes(1);
    expect(pagar).toHaveBeenCalledTimes(2);
    expect(aprovado).toHaveBeenCalledTimes(1);
    fixture.destroy();
    expect(unmountPagamento).toHaveBeenCalledTimes(1);
  });

  it.each([
    [METODO_PAGAMENTO.PIX, 'pix'],
    [METODO_PAGAMENTO.BOLETO, 'bolbradesco'],
  ])('exibe o status do método %s e consulta a cada 5 s até aprovar', async (metodo, payment_method_id) => {
    const { onSubmit } = await montar(metodo);
    vi.useFakeTimers();
    const pendente = vi.fn();
    const aprovado = vi.fn();
    fixture.componentInstance.pendente.subscribe(pendente);
    fixture.componentInstance.aprovado.subscribe(aprovado);
    pagar.mockReturnValue(of({ status: { nome: 'PENDENTE' }, idPagamentoGateway: '123' }));
    sincronizar.mockReturnValueOnce(of({ status: { nome: 'PENDENTE' } }))
      .mockReturnValueOnce(throwError(() => new Error('Falha temporária')))
      .mockReturnValueOnce(of({ status: { nome: 'APROVADO' } }));

    await onSubmit({ formData: { payment_method_id } });
    expect(pendente).toHaveBeenCalledTimes(1);
    expect(criar).toHaveBeenNthCalledWith(2, 'statusScreen', 'status-pagamento-brick-42',
      expect.objectContaining({ initialization: { paymentId: '123' } }),
    );
    await vi.advanceTimersByTimeAsync(4999);
    expect(sincronizar).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(sincronizar).toHaveBeenCalledExactlyOnceWith(42, '123');
    await vi.advanceTimersByTimeAsync(5000);
    expect(sincronizar).toHaveBeenCalledTimes(2);
    expect(aprovado).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(15000);
    expect(sincronizar).toHaveBeenCalledTimes(3);
    expect(aprovado).toHaveBeenCalledTimes(1);
    fixture.destroy();
    expect(unmountPagamento).toHaveBeenCalledTimes(1);
    expect(unmountStatus).toHaveBeenCalledTimes(1);
  });

  it('cancela a consulta ao destruir a página com Pix pendente', async () => {
    const { onSubmit } = await montar(METODO_PAGAMENTO.PIX);
    vi.useFakeTimers();
    pagar.mockReturnValue(of({ status: { nome: 'PENDENTE' }, idPagamentoGateway: '123' }));
    await onSubmit({ formData: { payment_method_id: 'pix' } });
    fixture.destroy();
    await vi.advanceTimersByTimeAsync(5000);
    expect(sincronizar).not.toHaveBeenCalled();
    expect(unmountStatus).toHaveBeenCalledTimes(1);
  });

  it('desmonta o Status Screen cuja inicialização termina após a destruição', async () => {
    const { onSubmit } = await montar(METODO_PAGAMENTO.PIX);
    let concluir!: () => void;
    const status = new Promise<{ unmount: typeof unmountStatus }>((resolve) => {
      concluir = () => resolve({ unmount: unmountStatus });
    });
    criar.mockReturnValueOnce(status);
    pagar.mockReturnValue(of({ status: { nome: 'PENDENTE' }, idPagamentoGateway: '123' }));

    await onSubmit({ formData: { payment_method_id: 'pix' } });
    expect(criar).toHaveBeenCalledTimes(2);
    fixture.destroy();
    concluir();
    await status;
    expect(unmountStatus).toHaveBeenCalledTimes(1);
  });
});
