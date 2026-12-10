import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { EMPTY, of, throwError } from 'rxjs';
import {
  NotaFiscal,
  Pedido,
  SITUACAO_NOTA_FISCAL,
  STATUS_PEDIDO,
  TIPO_ORIGEM_NOTA,
} from '../../../core/models/pedido.model';
import { NotaFiscalArquivoService } from '../../../core/services/nota-fiscal-arquivo.service';
import { PedidoService } from '../../../core/services/pedido.service';
import { PedidoDetalhe } from './pedido-detalhe';

const PEDIDO: Pedido = {
  id: 7,
  numero: 'AER-000007',
  status: { id: STATUS_PEDIDO.PAGO, nome: 'PAGO' },
  cliente: { id: 2, nome: 'Cliente Teste' },
  valorProdutos: 250,
  valorTotal: 250,
  valorFrete: 0,
  valorDesconto: 0,
  itens: [],
  enderecoEntrega: null,
  descontos: [],
  metodoPagamento: null,
  pagamentos: [],
  entrega: {
    modalidade: { id: 1, nome: 'EXPRESSA' },
    origemCalculo: { id: 1, nome: 'INTEGRACAO_AGREGADOR' },
    transportadora: null,
    codigoServicoTransportadora: null,
    custoCongelado: 0,
    prazoCongeladoDias: 5,
    codigoRastreio: null,
    urlEtiquetaFrete: null,
  },
};

function nota(situacao: keyof typeof SITUACAO_NOTA_FISCAL): NotaFiscal {
  return {
    id: 9,
    tipoOrigem: { id: TIPO_ORIGEM_NOTA.VENDA, nome: 'VENDA' },
    situacao: { id: SITUACAO_NOTA_FISCAL[situacao], nome: situacao },
    numero: null,
    serie: null,
    chaveAcesso: null,
    xmlUrl: '/notas-fiscais/9/xml',
    danfeUrl: '/notas-fiscais/9/danfe',
    dataEmissao: null,
  };
}

describe('PedidoDetalhe', () => {
  const buscarPorId = vi.fn(() => of(PEDIDO));
  const notasFiscais = vi.fn(() => of<NotaFiscal[]>([]));
  const emitirNotaFiscal = vi.fn(() => of(nota('PROCESSANDO')));
  const arquivo = vi.fn();

  beforeEach(() => {
    buscarPorId.mockReset().mockReturnValue(of(PEDIDO));
    notasFiscais.mockReset().mockReturnValue(of([]));
    emitirNotaFiscal.mockReset().mockReturnValue(of(nota('PROCESSANDO')));
    arquivo.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '7' }) } },
        },
        {
          provide: PedidoService,
          useValue: { buscarPorId, notasFiscais, emitirNotaFiscal, historico: () => of([]) },
        },
        { provide: NotaFiscalArquivoService, useValue: { arquivo } },
      ],
    });
  });

  function montar() {
    const fixture = TestBed.createComponent(PedidoDetalhe);
    fixture.detectChanges();
    const acoes: HTMLElement = fixture.nativeElement.querySelector('.acts');
    const botao = (rotulo: string) =>
      [...acoes.querySelectorAll('button')].find((elemento) => elemento.textContent.trim() === rotulo);
    return { fixture, acoes, botao };
  }

  it('emite a NF-e e recarrega as notas quando o pedido só tem nota de devolução', () => {
    const devolucao = {
      ...nota('AUTORIZADA'),
      id: 8,
      tipoOrigem: { id: TIPO_ORIGEM_NOTA.DEVOLUCAO, nome: 'DEVOLUCAO' },
    };
    notasFiscais
      .mockReturnValueOnce(of([devolucao]))
      .mockReturnValueOnce(of([devolucao, nota('PROCESSANDO')]));
    const { fixture, acoes, botao } = montar();

    expect(botao('DANFE')).toBeUndefined();
    botao('Emitir NF-e')!.click();
    fixture.detectChanges();

    expect(emitirNotaFiscal).toHaveBeenCalledExactlyOnceWith(7);
    expect(notasFiscais.mock.calls).toEqual([[7], [7]]);
    expect(acoes.textContent).toContain('NF-e em processamento');
  });

  it('atualiza uma NF-e em processamento e libera os arquivos após autorização', () => {
    notasFiscais
      .mockReturnValueOnce(of([nota('PROCESSANDO')]))
      .mockReturnValueOnce(of([nota('AUTORIZADA')]));
    arquivo.mockReturnValue(EMPTY);
    const { fixture, acoes, botao } = montar();

    expect(acoes.textContent).toContain('NF-e em processamento');
    expect(botao('DANFE')).toBeUndefined();
    expect(botao('XML')).toBeUndefined();
    botao('Atualizar')!.click();
    fixture.detectChanges();

    expect(notasFiscais.mock.calls).toEqual([[7], [7]]);
    botao('DANFE')!.click();
    botao('XML')!.click();
    expect(arquivo.mock.calls).toEqual([['/notas-fiscais/9/danfe'], ['/notas-fiscais/9/xml']]);
  });

  it('exibe a NF-e rejeitada sem ações da nota', () => {
    notasFiscais.mockReturnValue(of([nota('REJEITADA')]));
    const { acoes, botao } = montar();

    expect(acoes.textContent).toContain('NF-e rejeitada');
    expect(botao('DANFE')).toBeUndefined();
    expect(botao('XML')).toBeUndefined();
    expect(botao('Atualizar')).toBeUndefined();
    expect(botao('Emitir NF-e')).toBeUndefined();
  });

  it('mostra o detalhe do Problem quando a emissão falha', () => {
    const detail = 'A nota de venda só sai depois do pagamento.';
    emitirNotaFiscal.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 409, error: { detail } })),
    );
    const { fixture, botao } = montar();

    botao('Emitir NF-e')!.click();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain(detail);
    expect(notasFiscais).toHaveBeenCalledExactlyOnceWith(7);
  });

  it.each([null, 'https://example.com/etiqueta'])('exibe o link do Melhor Envio conforme a URL %s', (url) => {
    buscarPorId.mockReturnValue(
      of({ ...PEDIDO, entrega: { ...PEDIDO.entrega!, urlEtiquetaFrete: url } }),
    );
    const { acoes, botao } = montar();
    const link = acoes.querySelector<HTMLAnchorElement>('a');

    expect(botao('Imprimir etiqueta')).toBeDefined();
    if (url) {
      expect(link?.textContent.trim()).toBe('Etiqueta Melhor Envio');
      expect(link?.getAttribute('href')).toBe(url);
      expect(link?.target).toBe('_blank');
      expect(link?.rel).toBe('noopener');
    } else {
      expect(link).toBeNull();
    }
  });
});
