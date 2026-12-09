import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { MercadoPagoSdkService } from '../../../core/services/mercado-pago-sdk.service';
import { FormularioPagamento } from './formulario-pagamento';

const EMAIL = 'cliente@example.test';
const BIN = '41111111';
const CPF = { type: 'CPF', number: '00000000000' };
const PEDIDO = { id: 42, email: EMAIL };
const PENDENTE = { status: { nome: 'PENDENTE' }, idPagamentoGateway: '123' };
const APROVADO = { status: { nome: 'APROVADO' } };

describe('FormularioPagamento', () => {
  let fixture: ComponentFixture<FormularioPagamento>;
  let mudarBin: ((dados: { bin: string | null }) => void) | undefined;
  const montarCampo = vi.fn();
  const desmontarCampo = vi.fn();
  const atualizarCampo = vi.fn();
  const criarCampo = vi.fn((tipo: string) => {
    const campo = {
      mount: (id: string) => {
        montarCampo(tipo, id);
        return campo;
      },
      on: (_evento: string, callback: typeof mudarBin) => {
        if (tipo === 'cardNumber') mudarBin = callback;
      },
      unmount: desmontarCampo,
      update: atualizarCampo,
    };
    return campo;
  });
  const criarToken = vi.fn();
  const buscarMetodos = vi.fn();
  const buscarEmissores = vi.fn();
  const desmontarStatus = vi.fn();
  const criarStatus = vi.fn(async (_tipo: string, _id: string, configuracao: object) => {
    (configuracao as { callbacks: { onReady(): void } }).callbacks.onReady();
    return { unmount: desmontarStatus };
  });
  const carregarSdk = vi.fn();
  const pagar = vi.fn();
  const sincronizar = vi.fn();

  beforeEach(() => {
    vi.resetAllMocks();
    mudarBin = undefined;
    buscarMetodos.mockResolvedValue({
      results: [
        { id: 'debvisa', payment_type_id: 'debit_card' },
        {
          id: 'visa',
          payment_type_id: 'credit_card',
          additional_info_needed: ['issuer_id'],
          settings: [{ card_number: { length: 16 }, security_code: { length: 3 } }],
        },
      ],
    });
    buscarEmissores.mockResolvedValue([{ id: 25 }]);
    carregarSdk.mockResolvedValue({
      fields: { create: criarCampo, createCardToken: criarToken },
      getPaymentMethods: buscarMetodos,
      getIssuers: buscarEmissores,
      bricks: () => ({ create: criarStatus }),
    });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: MercadoPagoSdkService, useValue: { carregar: carregarSdk } },
        {
          provide: ContaPedidoService,
          useValue: { pagarComBrick: pagar, sincronizarPagamento: sincronizar },
        },
      ],
    });
    fixture = TestBed.createComponent(FormularioPagamento);
  });

  afterEach(() => vi.useRealTimers());

  async function montar(metodo: number): Promise<void> {
    fixture.componentRef.setInput('idPedido', 42);
    fixture.componentRef.setInput('total', 250);
    fixture.componentRef.setInput('metodo', metodo);
    fixture.componentRef.setInput('parcelas', 3);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function preencher(seletor: string, valor: string): HTMLInputElement {
    const campo: HTMLInputElement = fixture.nativeElement.querySelector(seletor);
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
    return campo;
  }

  function obterPedido() {
    return of(PEDIDO);
  }

  it('monta os campos seguros e refaz o token com as mesmas parcelas após recusa', async () => {
    await montar(METODO_PAGAMENTO.CARTAO);
    await vi.waitFor(() =>
      expect(montarCampo.mock.calls).toEqual([
        ['cardNumber', 'pagamento-cardNumber'],
        ['expirationDate', 'pagamento-expirationDate'],
        ['securityCode', 'pagamento-securityCode'],
      ]),
    );
    mudarBin?.({ bin: BIN });
    const nome = preencher('#nome-cartao', 'Cliente Teste');
    const cpf = preencher('#cpf-cartao', '000.000.000-00');
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#parc');
    expect(select.value).toBe('3');
    expect(select.disabled).toBe(true);
    criarToken
      .mockResolvedValueOnce({ id: 'token-teste' })
      .mockResolvedValueOnce({ id: 'novo-token' });
    pagar
      .mockReturnValueOnce(
        of({
          status: { nome: 'RECUSADO' },
          detalheStatus: 'cc_rejected_insufficient_amount',
        }),
      )
      .mockReturnValueOnce(of(APROVADO));
    const aprovado = vi.fn();
    fixture.componentInstance.aprovado.subscribe(aprovado);

    await fixture.componentInstance.pagar(obterPedido);
    fixture.detectChanges();
    expect(buscarMetodos).toHaveBeenCalledExactlyOnceWith({ bin: BIN });
    expect(buscarEmissores).toHaveBeenCalledExactlyOnceWith({ paymentMethodId: 'visa', bin: BIN });
    expect(atualizarCampo.mock.calls).toEqual([
      [{ settings: { length: 16 } }],
      [{ settings: { length: 3 } }],
    ]);
    expect(criarToken).toHaveBeenCalledExactlyOnceWith({
      cardholderName: 'Cliente Teste',
      identificationType: 'CPF',
      identificationNumber: CPF.number,
    });
    const dados = {
      paymentMethodId: 'visa',
      issuerId: '25',
      installments: 3,
      payer: { email: EMAIL, identification: CPF },
    };
    expect(pagar).toHaveBeenCalledExactlyOnceWith(42, { ...dados, token: 'token-teste' });
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain(
      'sem limite suficiente',
    );
    expect(nome.value).toBe('Cliente Teste');
    expect(cpf.value).toBe('000.000.000-00');
    expect(aprovado).not.toHaveBeenCalled();

    await fixture.componentInstance.pagar(obterPedido);
    expect(pagar).toHaveBeenNthCalledWith(2, 42, { ...dados, token: 'novo-token' });
    expect(criarCampo).toHaveBeenCalledTimes(3);
    expect(criarStatus).not.toHaveBeenCalled();
    expect(aprovado).toHaveBeenCalledExactlyOnceWith(42);
    fixture.destroy();
    expect(desmontarCampo).toHaveBeenCalledTimes(3);
  });

  it('exige CPF no boleto e o envia sem token de cartão', async () => {
    await montar(METODO_PAGAMENTO.BOLETO);
    const obter = vi.fn(obterPedido);
    await fixture.componentInstance.pagar(obter);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain(
      'CPF com 11 dígitos',
    );
    expect(obter).not.toHaveBeenCalled();
    expect(pagar).not.toHaveBeenCalled();

    preencher('#cpf-boleto', '000.000.000-00');
    pagar.mockReturnValue(of(APROVADO));
    await fixture.componentInstance.pagar(obter);
    expect(pagar).toHaveBeenCalledExactlyOnceWith(42, {
      paymentMethodId: 'bolbradesco',
      payer: { email: EMAIL, identification: CPF },
    });
    expect(carregarSdk).not.toHaveBeenCalled();
  });

  it.each([METODO_PAGAMENTO.PIX, METODO_PAGAMENTO.BOLETO])(
    'exibe o resultado do método %s e acompanha até aprovar',
    async (metodo) => {
      await montar(metodo);
      vi.useFakeTimers();
      if (metodo === METODO_PAGAMENTO.BOLETO) preencher('#cpf-boleto', '000.000.000-00');
      pagar.mockReturnValue(of(PENDENTE));
      sincronizar
        .mockReturnValueOnce(of(PENDENTE))
        .mockReturnValueOnce(throwError(() => new Error('Falha temporária')))
        .mockReturnValueOnce(of(APROVADO));
      const aprovado = vi.fn();
      fixture.componentInstance.aprovado.subscribe(aprovado);

      await fixture.componentInstance.pagar(obterPedido);
      expect(fixture.componentInstance.aguardando()).toBe(true);
      expect(criarStatus).toHaveBeenCalledExactlyOnceWith(
        'statusScreen',
        'status-pagamento',
        expect.objectContaining({ initialization: { paymentId: '123' } }),
      );
      await fixture.componentInstance.pagar(obterPedido);
      expect(pagar).toHaveBeenCalledTimes(1);
      await vi.advanceTimersByTimeAsync(4999);
      expect(sincronizar).not.toHaveBeenCalled();
      await vi.advanceTimersByTimeAsync(1);
      expect(sincronizar).toHaveBeenCalledExactlyOnceWith(42, '123');
      await vi.advanceTimersByTimeAsync(5000);
      expect(aprovado).not.toHaveBeenCalled();
      await vi.advanceTimersByTimeAsync(15000);
      expect(sincronizar).toHaveBeenCalledTimes(3);
      expect(aprovado).toHaveBeenCalledExactlyOnceWith(42);
      expect(desmontarStatus).toHaveBeenCalledTimes(1);
    },
  );

  it('reabre a mesma tela e permite pagar o mesmo pedido se o Pix deixa de estar pendente', async () => {
    await montar(METODO_PAGAMENTO.PIX);
    vi.useFakeTimers();
    pagar.mockReturnValueOnce(of(PENDENTE)).mockReturnValueOnce(of(APROVADO));
    sincronizar.mockReturnValue(of({ status: { nome: 'RECUSADO' } }));
    await fixture.componentInstance.pagar(obterPedido);
    await vi.advanceTimersByTimeAsync(5000);
    expect(fixture.componentInstance.aguardando()).toBe(false);
    expect(desmontarStatus).toHaveBeenCalledTimes(1);

    await fixture.componentInstance.pagar(obterPedido);
    const dados = { paymentMethodId: 'pix', payer: { email: EMAIL } };
    expect(pagar.mock.calls).toEqual([
      [42, dados],
      [42, dados],
    ]);
  });

  it('cancela a consulta e desmonta o Status Screen inicializado depois da destruição', async () => {
    await montar(METODO_PAGAMENTO.PIX);
    vi.useFakeTimers();
    let concluir!: () => void;
    const status = new Promise<{ unmount: typeof desmontarStatus }>((resolve) => {
      concluir = () => resolve({ unmount: desmontarStatus });
    });
    criarStatus.mockReturnValueOnce(status);
    pagar.mockReturnValue(of(PENDENTE));

    await fixture.componentInstance.pagar(obterPedido);
    expect(criarStatus).toHaveBeenCalledTimes(1);
    fixture.destroy();
    concluir();
    await status;
    await vi.advanceTimersByTimeAsync(5000);
    expect(sincronizar).not.toHaveBeenCalled();
    expect(desmontarStatus).toHaveBeenCalledTimes(1);
  });
});
