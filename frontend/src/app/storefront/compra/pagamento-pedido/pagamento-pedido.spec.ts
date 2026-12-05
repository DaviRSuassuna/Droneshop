import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { Pedido, STATUS_PEDIDO } from '../../../core/models/pedido.model';
import { AuthService } from '../../../core/services/auth.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { MercadoPagoSdkService } from '../../../core/services/mercado-pago-sdk.service';
import { PagamentoBrick } from '../pagamento-brick/pagamento-brick';
import { PagamentoPedido } from './pagamento-pedido';

const PEDIDO: Pedido = {
  id: 42,
  numero: '2026-0042',
  status: { id: STATUS_PEDIDO.PENDENTE, nome: 'PENDENTE' },
  cliente: { id: 7, nome: 'Cliente Teste' },
  valorProdutos: 240.5,
  valorFrete: 10,
  valorDesconto: 0,
  valorTotal: 250.5,
  itens: [],
  enderecoEntrega: null,
  descontos: [],
  metodoPagamento: { id: METODO_PAGAMENTO.CARTAO, nome: 'CARTAO' },
  parcelas: 3,
  pagamentos: [],
  entrega: null,
};
const EMAIL = 'cliente@example.test';

describe('PagamentoPedido', () => {
  const buscar = vi.fn();
  const eu = vi.fn();
  let fixture: ComponentFixture<PagamentoPedido>;

  beforeEach(() => {
    vi.resetAllMocks();
    eu.mockReturnValue(of({ email: EMAIL }));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '42' })) } },
        { provide: ContaPedidoService, useValue: { buscar } },
        { provide: AuthService, useValue: { eu } },
        {
          provide: MercadoPagoSdkService,
          useValue: {
            carregar: async () => ({ bricks: () => ({ create: async () => ({ unmount() {} }) }) }),
          },
        },
      ],
    });
  });

  function abrir(): HTMLElement {
    fixture = TestBed.createComponent(PagamentoPedido);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('carrega o pedido existente e passa os dados ao Brick antes de redirecionar na aprovação', () => {
    const resposta = new Subject<Pedido>();
    buscar.mockReturnValue(resposta);
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const pagina = abrir();
    expect(buscar).toHaveBeenCalledExactlyOnceWith(42);
    expect(pagina.textContent).toContain('Carregando pedido');
    expect(pagina.querySelector('app-pagamento-brick')).toBeNull();

    resposta.next(PEDIDO);
    resposta.complete();
    fixture.detectChanges();

    expect(eu).toHaveBeenCalledTimes(1);
    expect(pagina.textContent).toContain('#2026-0042');
    expect(pagina.textContent).toContain('250,50');
    expect(pagina.textContent).toContain('Cartão de crédito');
    const brick = fixture.debugElement.query(By.directive(PagamentoBrick)).injector.get(PagamentoBrick);
    expect(brick.idPedido()).toBe(42);
    expect(brick.total()).toBe(250.5);
    expect(brick.metodo()).toBe(METODO_PAGAMENTO.CARTAO);
    expect(brick.parcelas()).toBe(3);
    expect(brick.email()).toBe(EMAIL);

    brick.pendente.emit();
    expect(navegar).not.toHaveBeenCalled();
    brick.aprovado.emit();
    expect(navegar).toHaveBeenCalledExactlyOnceWith(['/pedido-confirmado', 42]);
  });

  it.each([
    [{ status: { id: STATUS_PEDIDO.PAGO, nome: 'PAGO' } }, 'não está aguardando pagamento'],
    [{ metodoPagamento: { id: METODO_PAGAMENTO.FATURAMENTO_PJ, nome: 'FATURAMENTO_PJ' } }, 'faturamento PJ'],
    [{ metodoPagamento: null }, 'método de pagamento deste pedido está indisponível'],
  ])('mostra o motivo e o link de retorno quando o pedido não aceita o Brick', (mudanca, mensagem) => {
    buscar.mockReturnValue(of({ ...PEDIDO, ...mudanca }));
    const pagina = abrir();

    expect(pagina.textContent).toContain(mensagem);
    expect(pagina.querySelector('a')?.getAttribute('href')).toBe('/conta/pedidos');
    expect(pagina.querySelector('app-pagamento-brick')).toBeNull();
    expect(eu).not.toHaveBeenCalled();
  });

  it('mostra o link de retorno quando a consulta falha', () => {
    buscar.mockReturnValue(throwError(() => new Error('Falha na consulta')));
    const pagina = abrir();

    expect(pagina.textContent).toContain('Não foi possível carregar o pagamento do pedido');
    expect(pagina.querySelector('a')?.getAttribute('href')).toBe('/conta/pedidos');
    expect(pagina.querySelector('app-pagamento-brick')).toBeNull();
  });
});
