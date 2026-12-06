import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PagamentoPedido, Pedido } from '../../../core/models/pedido.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { Confirmacao } from './confirmacao';

const CARTAO = { id: METODO_PAGAMENTO.CARTAO, nome: 'CARTAO' };
const PIX = { id: METODO_PAGAMENTO.PIX, nome: 'PIX' };
const BOLETO = { id: METODO_PAGAMENTO.BOLETO, nome: 'BOLETO' };
const FATURAMENTO = { id: METODO_PAGAMENTO.FATURAMENTO_PJ, nome: 'FATURAMENTO_PJ' };
const PAGAMENTO: PagamentoPedido = {
  id: 1,
  metodo: CARTAO,
  status: { id: 1, nome: 'PENDENTE' },
  valor: 100,
  vigente: true,
  gatewayTransacaoId: '123',
  dataCadastro: '2026-12-04',
};
const PEDIDO: Pedido = {
  id: 42,
  numero: '42',
  status: { id: 1, nome: 'PENDENTE' },
  cliente: { id: 10, nome: 'Cliente teste' },
  valorProdutos: 100,
  valorTotal: 100,
  valorFrete: 0,
  valorDesconto: 0,
  itens: [],
  descontos: [],
  enderecoEntrega: null,
  entrega: null,
  metodoPagamento: CARTAO,
  pagamentos: [],
};

describe('Confirmacao', () => {
  const buscar = vi.fn();
  const sincronizarPagamento = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: {
            paramMap: convertToParamMap({ id: '42' }),
            queryParamMap: convertToParamMap({ payment_id: '999' }),
          } },
        },
        { provide: ContaPedidoService, useValue: { buscar, sincronizarPagamento } },
      ],
    });
  });

  it.each([
    [CARTAO, { id: 2, nome: 'APROVADO' }, 'Pagamento aprovado', true],
    [PIX, PAGAMENTO.status, 'Aguardando pagamento via Pix', false],
    [BOLETO, PAGAMENTO.status, 'Aguardando pagamento do boleto', false],
    [FATURAMENTO, PAGAMENTO.status, 'Faturamento em análise', false],
    [CARTAO, { id: 3, nome: 'RECUSADO' }, 'Pagamento não aprovado', false],
    [CARTAO, null, 'Pagamento não concluído', false],
  ])('exibe o status vigente de $nome (%j)', (metodo, status, titulo, confirmado) => {
    buscar.mockReturnValue(of({
      ...PEDIDO,
      metodoPagamento: metodo,
      pagamentos: [
        { ...PAGAMENTO, vigente: false },
        ...(status ? [{ ...PAGAMENTO, id: 2, metodo, status }] : []),
      ],
    }));
    const fixture = TestBed.createComponent(Confirmacao);
    fixture.detectChanges();
    const pagina: HTMLElement = fixture.nativeElement;

    expect(buscar).toHaveBeenCalledExactlyOnceWith(42);
    expect(sincronizarPagamento).not.toHaveBeenCalled();
    expect(pagina.querySelector('h1')?.textContent).toBe(titulo);
    expect(pagina.textContent?.includes('Pedido confirmado')).toBe(confirmado);
    expect(pagina.textContent?.includes('Total pago')).toBe(confirmado);
  });
});
