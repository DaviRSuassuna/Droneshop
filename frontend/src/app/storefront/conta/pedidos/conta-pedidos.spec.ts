import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PedidoListagem, STATUS_PEDIDO } from '../../../core/models/pedido.model';
import { AuthService } from '../../../core/services/auth.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { ContaPedidos } from './conta-pedidos';

@Component({ template: '' })
class DestinoPagamento {}

const PENDENTE: PedidoListagem = {
  id: 42,
  numero: '2026-0042',
  status: { id: STATUS_PEDIDO.PENDENTE, nome: 'PENDENTE' },
  cliente: { id: 7, nome: 'Cliente Teste' },
  valorTotal: 250,
  quantidadeItens: 1,
  dataCadastro: new Date().toISOString(),
  metodoPagamento: { id: METODO_PAGAMENTO.PIX, nome: 'PIX' },
};
const PAGO: PedidoListagem = {
  ...PENDENTE,
  id: 43,
  numero: '2026-0043',
  status: { id: STATUS_PEDIDO.PAGO, nome: 'PAGO' },
};

describe('ContaPedidos', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'conta/pedidos', component: ContaPedidos },
          { path: 'pedido/:id/pagamento', component: DestinoPagamento },
        ]),
        { provide: AuthService, useValue: { eu: () => of({ nome: 'Cliente Teste' }) } },
        { provide: CarrinhoService, useValue: {} },
        {
          provide: ContaPedidoService,
          useValue: {
            listar: () => of({ items: [PENDENTE, PAGO], totalItems: 2 }),
            buscar: () => of({ ...PENDENTE, descontos: [] }),
            historico: () => of([]),
            rastreio: () => of(null),
            notas: () => of([]),
          },
        },
      ],
    });
  });

  it.each(['Pagar pedido', 'Pagar agora'])('navega para o pagamento do pedido pelo link "%s"', async (rotulo) => {
    const tela = await RouterTestingHarness.create('/conta/pedidos');
    const links = [...tela.routeNativeElement!.querySelectorAll<HTMLAnchorElement>('a')];
    const link = links.find((a) => a.textContent.trim() === rotulo);
    expect(link?.getAttribute('href')).toBe('/pedido/42/pagamento');
    expect(links.some((a) => a.getAttribute('href') === '/pedido/43/pagamento')).toBe(false);

    link!.click();
    await tela.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/pedido/42/pagamento');
  });
});
