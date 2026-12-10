import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import {
  NotaFiscal,
  PedidoListagem,
  SITUACAO_NOTA_FISCAL,
  STATUS_PEDIDO,
  TIPO_ORIGEM_NOTA,
} from '../../../core/models/pedido.model';
import { AuthService } from '../../../core/services/auth.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { NotaFiscalArquivoService } from '../../../core/services/nota-fiscal-arquivo.service';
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
  const notas = vi.fn(() => of<NotaFiscal[]>([]));
  const arquivo = vi.fn();

  beforeEach(() => {
    notas.mockReset().mockReturnValue(of([]));
    arquivo.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'conta/pedidos', component: ContaPedidos },
          { path: 'pedido/:id/pagamento', component: DestinoPagamento },
        ]),
        { provide: AuthService, useValue: { eu: () => of({ nome: 'Cliente Teste' }) } },
        { provide: CarrinhoService, useValue: {} },
        { provide: NotaFiscalArquivoService, useValue: { arquivo } },
        {
          provide: ContaPedidoService,
          useValue: {
            listar: () => of({ items: [PENDENTE, PAGO], totalItems: 2 }),
            buscar: () => of({ ...PENDENTE, descontos: [] }),
            historico: () => of([]),
            rastreio: () => of(null),
            notas,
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

  it.each([
    ['AUTORIZADA', true, false],
    ['PROCESSANDO', false, true],
    ['REJEITADA', false, false],
  ] as const)('exibe o bloco de nota %s conforme a situação', async (situacao, baixa, processando) => {
    notas.mockReturnValue(of([
      {
        id: 9,
        tipoOrigem: { id: TIPO_ORIGEM_NOTA.VENDA, nome: 'VENDA' },
        situacao: { id: SITUACAO_NOTA_FISCAL[situacao], nome: situacao },
        numero: processando ? null : '123',
        serie: null,
        chaveAcesso: null,
        xmlUrl: '/notas-fiscais/9/xml',
        danfeUrl: '/notas-fiscais/9/danfe',
        dataEmissao: null,
      },
    ]));
    const tela = await RouterTestingHarness.create('/conta/pedidos');
    const bloco = [...tela.routeNativeElement!.querySelectorAll('.formnote')]
      .find((elemento) => elemento.textContent.trim().startsWith('NF-e'));
    const botoes = bloco ? [...bloco.querySelectorAll('button')].map((botao) => botao.textContent.trim()) : [];

    expect(!!bloco).toBe(baixa || processando);
    expect(botoes).toEqual(baixa ? ['DANFE', 'XML'] : []);
    expect(bloco?.textContent.includes('Em processamento') ?? false).toBe(processando);

    if (processando) {
      expect(bloco?.textContent.replace(/\s+/g, ' ').trim()).toBe('NF-e · Em processamento');
      const atalho = [...tela.routeNativeElement!.querySelectorAll('a')]
        .find((elemento) => elemento.textContent.trim() === 'Nota fiscal');
      atalho!.click();
      expect(arquivo).not.toHaveBeenCalled();
    }
    if (baixa) {
      expect(bloco?.textContent).toContain('NF-e 123');
    }
  });
});
