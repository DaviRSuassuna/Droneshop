import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { environment } from '../../../../environments/environment';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { ClienteService } from '../../../core/services/cliente.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { ContaService } from '../../../core/services/conta.service';
import { FormularioPagamento } from './formulario-pagamento';

const PEDIDO = 42;
const PERFIL = { tipoPessoa: { id: 1 }, documento: '12345678909', telefone: '11900000000' };
const CARTOES = [
  { id: 7, ultimosDigitos: '4417', bandeira: 'Visa', validade: '09/29', padrao: true },
  { id: 8, ultimosDigitos: '8032', bandeira: 'Mastercard', validade: '03/28', padrao: false },
];
const PENDENTE = {
  status: { nome: 'PENDENTE' },
  idPagamentoGateway: 'pay_teste',
  qrCode: 'pix-copia-e-cola',
  qrCodeBase64: 'cGl4',
};
const APROVADO = { status: { nome: 'APROVADO' } };
const SIMULACAO_AMBIENTE = environment.simularPix;

describe('FormularioPagamento', () => {
  let fixture: ComponentFixture<FormularioPagamento>;
  let pagina: HTMLElement;
  const perfil = vi.fn();
  const cartoes = vi.fn();
  const pagarCheckout = vi.fn();
  const sincronizarPagamento = vi.fn();
  const simularPix = vi.fn();

  beforeEach(() => {
    vi.resetAllMocks();
    perfil.mockReturnValue(of(PERFIL));
    cartoes.mockReturnValue(of([]));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ClienteService, useValue: { perfil } },
        { provide: ContaService, useValue: { cartoes } },
        { provide: ContaPedidoService, useValue: { pagarCheckout, sincronizarPagamento, simularPix } },
      ],
    });
  });

  afterEach(() => {
    environment.simularPix = SIMULACAO_AMBIENTE;
    vi.useRealTimers();
  });

  function montar(metodo: number, simulacao = false): void {
    environment.simularPix = simulacao;
    fixture = TestBed.createComponent(FormularioPagamento);
    pagina = fixture.nativeElement;
    fixture.componentRef.setInput('idPedido', PEDIDO);
    fixture.componentRef.setInput('total', 250);
    fixture.componentRef.setInput('metodo', metodo);
    fixture.componentRef.setInput('parcelas', 3);
    fixture.componentRef.setInput('endereco', { cep: '89223-005', numero: '277' });
    fixture.detectChanges();
  }

  function campo(seletor: string): HTMLInputElement {
    return pagina.querySelector<HTMLInputElement>(seletor)!;
  }

  function preencher(seletor: string, valor: string): HTMLInputElement {
    const input = campo(seletor);
    input.value = valor;
    input.dispatchEvent(new Event('input'));
    return input;
  }

  function preencherCartao(): void {
    preencher('#numero-cartao', '4111111111111111');
    preencher('#nome-cartao', 'Cliente Teste');
    preencher('#validade-cartao', '0599');
    preencher('#cvv-cartao', '123');
  }

  function obterPedido() {
    return of(PEDIDO);
  }

  function botao(rotulo: string): HTMLButtonElement | undefined {
    return Array.from(pagina.querySelectorAll('button')).find((b) => b.textContent?.trim() === rotulo);
  }

  it('envia o cartão com as parcelas do pedido, usa o telefone do perfil e permite editar o CPF', async () => {
    montar(METODO_PAGAMENTO.CARTAO);
    expect(campo('#cpf-cartao').value).toBe('123.456.789-09');
    expect(campo('#telefone-cartao')).toBeNull();
    const select = pagina.querySelector<HTMLSelectElement>('#parc')!;
    expect(select.value).toBe('3');
    expect(select.disabled).toBe(true);

    preencherCartao();
    preencher('#cpf-cartao', '00000000000');
    campo('input[type="checkbox"]').click();
    fixture.detectChanges();
    expect(campo('#numero-cartao').value).toBe('4111 1111 1111 1111');
    expect(campo('#validade-cartao').value).toBe('05/99');
    expect(pagina.textContent).toContain('Visa');

    pagarCheckout
      .mockReturnValueOnce(of({ status: { nome: 'RECUSADO' }, detalheStatus: 'Cartão sem saldo.' }))
      .mockReturnValueOnce(of(APROVADO));
    const aprovado = vi.fn();
    fixture.componentInstance.aprovado.subscribe(aprovado);

    await fixture.componentInstance.pagar(obterPedido);
    fixture.detectChanges();
    const dados = {
      metodo: 'CARTAO_CREDITO',
      parcelas: 3,
      cartao: { titular: 'Cliente Teste', numero: '4111111111111111', mesValidade: '05', anoValidade: '2099', cvv: '123' },
      salvarCartao: true,
      titular: { cpf: '00000000000', cep: '89223005', numeroEndereco: '277', telefone: '11900000000' },
    };
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(PEDIDO, dados);
    expect(TestBed.inject(AvisoService).mensagem()).toBe('Cartão sem saldo.');
    expect(TestBed.inject(AvisoService).tipo()).toBe('erro');
    expect(campo('#nome-cartao').value).toBe('Cliente Teste');
    expect(campo('#cpf-cartao').value).toBe('000.000.000-00');
    expect(aprovado).not.toHaveBeenCalled();

    await fixture.componentInstance.pagar(obterPedido);
    expect(pagarCheckout).toHaveBeenNthCalledWith(2, PEDIDO, dados);
    expect(aprovado).toHaveBeenCalledExactlyOnceWith(PEDIDO);
  });

  it('pede o telefone quando falta no perfil e só abre o pedido com os dados completos', async () => {
    perfil.mockReturnValue(of({ ...PERFIL, telefone: null }));
    montar(METODO_PAGAMENTO.CARTAO);
    preencherCartao();
    const obter = vi.fn(obterPedido);
    await fixture.componentInstance.pagar(obter);
    fixture.detectChanges();
    expect(pagina.querySelector('[role="alert"]')?.textContent).toContain('telefone');
    expect(obter).not.toHaveBeenCalled();
    expect(pagarCheckout).not.toHaveBeenCalled();

    const telefone = preencher('#telefone-cartao', '11911112222');
    expect(telefone.value).toBe('(11) 91111-2222');
    pagarCheckout.mockReturnValue(of(APROVADO));
    await fixture.componentInstance.pagar(obter);
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(
      PEDIDO,
      expect.objectContaining({
        salvarCartao: false,
        titular: { cpf: '12345678909', cep: '89223005', numeroEndereco: '277', telefone: '11911112222' },
      }),
    );
  });

  it('mostra os cartões salvos e paga com o ID escolhido sem pedir CVV', async () => {
    cartoes.mockReturnValue(of(CARTOES));
    pagarCheckout.mockReturnValue(of(APROVADO));
    montar(METODO_PAGAMENTO.CARTAO);

    expect(cartoes).toHaveBeenCalledTimes(1);
    expect(perfil).not.toHaveBeenCalled();
    expect(pagina.textContent).toContain('•••• •••• •••• 4417');
    expect(pagina.textContent).toContain('VALIDADE 03/28');
    expect(campo('input[aria-label*="4417"]').checked).toBe(true);
    campo('input[aria-label*="8032"]').click();
    fixture.detectChanges();
    expect(campo('#cvv-cartao')).toBeNull();
    expect(campo('#cpf-cartao')).toBeNull();
    expect(pagina.querySelector<HTMLSelectElement>('#parc')?.value).toBe('3');

    await fixture.componentInstance.pagar(obterPedido);
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(PEDIDO, {
      metodo: 'CARTAO_CREDITO', parcelas: 3, idCartaoSalvo: 8,
    });
  });

  it('exibe os campos de cartão novo ao escolher usar outro cartão', () => {
    cartoes.mockReturnValue(of(CARTOES));
    montar(METODO_PAGAMENTO.CARTAO);

    expect(campo('#numero-cartao')).toBeNull();
    campo('.outro-cartao input').click();
    fixture.detectChanges();

    expect(perfil).toHaveBeenCalledTimes(1);
    expect(campo('#numero-cartao')).not.toBeNull();
    expect(campo('#cvv-cartao')).not.toBeNull();
    expect(campo('#cpf-cartao').value).toBe('123.456.789-09');
  });

  it('exibe a imagem e o código Pix, mantém a consulta após falha temporária e emite a aprovação', async () => {
    montar(METODO_PAGAMENTO.PIX);
    expect(campo('#documento-pagador').value).toBe('123.456.789-09');
    vi.useFakeTimers();
    pagarCheckout.mockReturnValue(of(PENDENTE));
    sincronizarPagamento
      .mockReturnValueOnce(of(PENDENTE))
      .mockReturnValueOnce(throwError(() => new Error('Falha temporária')))
      .mockReturnValueOnce(of(APROVADO));
    const aprovado = vi.fn();
    fixture.componentInstance.aprovado.subscribe(aprovado);

    await fixture.componentInstance.pagar(obterPedido);
    fixture.detectChanges();
    expect(perfil).toHaveBeenCalledTimes(1);
    expect(cartoes).not.toHaveBeenCalled();
    expect(pagarCheckout).toHaveBeenCalledExactlyOnceWith(PEDIDO, {
      metodo: 'PIX', documentoPagador: PERFIL.documento,
    });
    expect(fixture.componentInstance.aguardando()).toBe(true);
    expect(pagina.querySelector('img')?.getAttribute('src')).toBe('data:image/png;base64,cGl4');
    expect(pagina.querySelector('textarea')?.value).toBe('pix-copia-e-cola');
    expect(botao('Simular pagamento')).toBeUndefined();
    expect(botao('Copiar código Pix')).toBeDefined();
    await fixture.componentInstance.pagar(obterPedido);
    expect(pagarCheckout).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(4999);
    expect(sincronizarPagamento).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(sincronizarPagamento).toHaveBeenCalledExactlyOnceWith(PEDIDO, 'pay_teste');
    await vi.advanceTimersByTimeAsync(5000);
    expect(aprovado).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(10000);
    expect(sincronizarPagamento).toHaveBeenCalledTimes(3);
    expect(aprovado).toHaveBeenCalledExactlyOnceWith(PEDIDO);
  });

  it('associa o erro 400 do documento Pix ao campo e envia a correção sem máscara', async () => {
    montar(METODO_PAGAMENTO.PIX);
    const mensagem = 'CPF ou CNPJ do pagador inválido (back)';
    pagarCheckout
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({
        status: 400,
        error: { errors: [{ field: 'documentoPagador', message: mensagem }] },
      })))
      .mockReturnValueOnce(of(APROVADO));

    await fixture.componentInstance.pagar(obterPedido);
    fixture.detectChanges();
    const documento = campo('#documento-pagador');
    expect(documento.getAttribute('aria-invalid')).toBe('true');
    expect(documento.nextElementSibling?.textContent).toBe(mensagem);
    expect(documento.getAttribute('aria-describedby')).toBe(documento.nextElementSibling?.id);
    expect(TestBed.inject(AvisoService).visivel()).toBe(false);

    expect(preencher('#documento-pagador', '11222333000181').value).toBe('11.222.333/0001-81');
    fixture.detectChanges();
    expect(documento.getAttribute('aria-invalid')).toBeNull();
    await fixture.componentInstance.pagar(obterPedido);
    expect(pagarCheckout).toHaveBeenNthCalledWith(2, PEDIDO, {
      metodo: 'PIX', documentoPagador: '11222333000181',
    });
  });

  it('pede o documento Pix antes de abrir o pedido quando o perfil não tem documento', async () => {
    perfil.mockReturnValue(of({ ...PERFIL, documento: null }));
    montar(METODO_PAGAMENTO.PIX);
    const obter = vi.fn(obterPedido);
    expect(campo('#documento-pagador').value).toBe('');

    await fixture.componentInstance.pagar(obter);
    fixture.detectChanges();

    expect(campo('#documento-pagador').nextElementSibling?.textContent)
      .toBe('Informe o CPF ou CNPJ do pagador.');
    expect(obter).not.toHaveBeenCalled();
  });

  it('simula o Pix em dev e encerra o acompanhamento ao receber a aprovação', async () => {
    montar(METODO_PAGAMENTO.PIX, true);
    vi.useFakeTimers();
    pagarCheckout.mockReturnValue(of(PENDENTE));
    simularPix.mockReturnValue(of(APROVADO));
    const aprovado = vi.fn();
    fixture.componentInstance.aprovado.subscribe(aprovado);
    expect(botao('Simular pagamento')).toBeUndefined();

    await fixture.componentInstance.pagar(obterPedido);
    fixture.detectChanges();
    botao('Simular pagamento')!.click();
    await Promise.resolve();
    fixture.detectChanges();

    expect(simularPix).toHaveBeenCalledExactlyOnceWith(PEDIDO);
    expect(aprovado).toHaveBeenCalledExactlyOnceWith(PEDIDO);
    expect(pagina.querySelector('textarea')).toBeNull();
    await vi.advanceTimersByTimeAsync(5000);
    expect(sincronizarPagamento).not.toHaveBeenCalled();
  });

  it('libera uma nova tentativa no mesmo pedido quando o Pix deixa de estar pendente', async () => {
    montar(METODO_PAGAMENTO.PIX);
    vi.useFakeTimers();
    pagarCheckout.mockReturnValueOnce(of(PENDENTE)).mockReturnValueOnce(of(APROVADO));
    sincronizarPagamento.mockReturnValue(of({ status: { nome: 'RECUSADO' } }));
    await fixture.componentInstance.pagar(obterPedido);
    await vi.advanceTimersByTimeAsync(5000);
    expect(fixture.componentInstance.aguardando()).toBe(false);

    await fixture.componentInstance.pagar(obterPedido);
    expect(pagarCheckout.mock.calls).toEqual([
      [PEDIDO, { metodo: 'PIX', documentoPagador: PERFIL.documento }],
      [PEDIDO, { metodo: 'PIX', documentoPagador: PERFIL.documento }],
    ]);
  });

  it('cancela a consulta ao sair do formulário com Pix pendente', async () => {
    montar(METODO_PAGAMENTO.PIX);
    vi.useFakeTimers();
    pagarCheckout.mockReturnValue(of(PENDENTE));

    await fixture.componentInstance.pagar(obterPedido);
    fixture.destroy();
    await vi.advanceTimersByTimeAsync(5000);

    expect(sincronizarPagamento).not.toHaveBeenCalled();
  });
});
