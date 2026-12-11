import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { EMPTY, Subject, of, throwError } from 'rxjs';
import { UnidadeIndividual } from '../../../core/models/estoque.model';
import {
  ItemPedido,
  NotaFiscal,
  Pedido,
  SITUACAO_NOTA_FISCAL,
  STATUS_PEDIDO,
  TIPO_ORIGEM_NOTA,
} from '../../../core/models/pedido.model';
import { EstoqueService } from '../../../core/services/estoque.service';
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

const PEDIDO_ENVIADO: Pedido = {
  ...PEDIDO,
  status: { id: STATUS_PEDIDO.ENVIADO, nome: 'ENVIADO' },
};

const DRONE: ItemPedido = {
  id: 19,
  produto: { id: 31, sku: 'DRN-31', nome: 'Drone' },
  quantidade: 2,
  precoUnitarioCongelado: 125,
  subtotal: 250,
  exigeNumeroSerie: true,
  unidades: [{ id: 8, numeroSerie: 'SN-41' }],
};

const UNIDADE_NOVA: UnidadeIndividual = {
  id: 9,
  produto: DRONE.produto,
  numeroSerie: 'SN-42',
  registroAnac: null,
  status: { id: 1, nome: 'DISPONIVEL' },
  validadeGarantia: null,
  itemPedido: null,
};

const PAGINA_DE_UNIDADES_VAZIA = { items: [], page: 0, pageSize: 10, totalItems: 0, totalPages: 0 };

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
  const simularRastreio = vi.fn(() => of({ processados: 1 }));
  const consultarNfe = vi.fn(() => of({ processados: 1 }));
  const arquivo = vi.fn();
  const alterarStatus = vi.fn(() => of(undefined));
  const vincularUnidades = vi.fn(() => of(undefined));
  const listarUnidadesDisponiveis = vi.fn<EstoqueService['listarUnidadesDisponiveis']>();
  const criarUnidade = vi.fn(() => of(UNIDADE_NOVA));

  beforeEach(() => {
    buscarPorId.mockReset().mockReturnValue(of(PEDIDO));
    notasFiscais.mockReset().mockReturnValue(of([]));
    emitirNotaFiscal.mockReset().mockReturnValue(of(nota('PROCESSANDO')));
    simularRastreio.mockReset().mockReturnValue(of({ processados: 1 }));
    consultarNfe.mockReset().mockReturnValue(of({ processados: 1 }));
    arquivo.mockReset();
    alterarStatus.mockReset().mockReturnValue(of(undefined));
    vincularUnidades.mockReset().mockReturnValue(of(undefined));
    listarUnidadesDisponiveis.mockReset().mockReturnValue(of(PAGINA_DE_UNIDADES_VAZIA));
    criarUnidade.mockReset().mockReturnValue(of(UNIDADE_NOVA));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '7' }) } },
        },
        {
          provide: PedidoService,
          useValue: {
            buscarPorId,
            notasFiscais,
            emitirNotaFiscal,
            simularRastreio,
            consultarNfe,
            alterarStatus,
            vincularUnidades,
            historico: () => of([]),
          },
        },
        { provide: EstoqueService, useValue: { listarUnidadesDisponiveis, criarUnidade } },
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

  it('cria a unidade que falta e vincula as duas séries ao item', () => {
    buscarPorId.mockReturnValue(of({ ...PEDIDO, itens: [DRONE] }));
    const { fixture } = montar();
    const tela: HTMLElement = fixture.nativeElement;
    tela.querySelectorAll<HTMLInputElement>('input[name="numeroSerie"]')[1].value = ' SN-42 ';
    tela.querySelector<HTMLButtonElement>('.series button')!.click();
    fixture.detectChanges();

    expect(listarUnidadesDisponiveis).toHaveBeenCalledExactlyOnceWith(31, 'SN-42', 0);
    expect(criarUnidade).toHaveBeenCalledExactlyOnceWith({ idProduto: 31, numeroSerie: 'SN-42' });
    expect(vincularUnidades).toHaveBeenCalledExactlyOnceWith(7, 19, [8, 9]);
  });

  it('reutiliza uma série disponível que aparece em outra página da busca', () => {
    buscarPorId.mockReturnValue(of({ ...PEDIDO, itens: [DRONE] }));
    listarUnidadesDisponiveis
      .mockReturnValueOnce(of({
        ...PAGINA_DE_UNIDADES_VAZIA,
        items: [{ ...UNIDADE_NOVA, id: 58, numeroSerie: 'SN-420' }],
        totalPages: 2,
      }))
      .mockReturnValueOnce(of({ ...PAGINA_DE_UNIDADES_VAZIA, page: 1, items: [UNIDADE_NOVA] }));
    const { fixture } = montar();
    const tela: HTMLElement = fixture.nativeElement;
    tela.querySelectorAll<HTMLInputElement>('input[name="numeroSerie"]')[1].value = 'sn-42';
    tela.querySelector<HTMLButtonElement>('.series button')!.click();

    expect(listarUnidadesDisponiveis).toHaveBeenLastCalledWith(31, 'sn-42', 1);
    expect(criarUnidade).not.toHaveBeenCalled();
    expect(vincularUnidades).toHaveBeenCalledExactlyOnceWith(7, 19, [8, 9]);
  });

  it('preenche uma linha por unidade com as séries vinculadas', () => {
    buscarPorId.mockReturnValue(of({ ...PEDIDO, itens: [DRONE] }));
    const { fixture } = montar();
    const tela: HTMLElement = fixture.nativeElement;
    const campos = tela.querySelectorAll<HTMLInputElement>('input[name="numeroSerie"]');

    expect([...campos].map((campo) => campo.value)).toEqual(['SN-41', '']);
  });

  it('exibe a mensagem do campo retornada pela API ao salvar uma série', () => {
    buscarPorId.mockReturnValue(of({ ...PEDIDO, itens: [DRONE] }));
    const mensagem = 'Número de série já cadastrado (back)';
    criarUnidade.mockReturnValueOnce(throwError(() => new HttpErrorResponse({
      status: 400,
      error: { errors: [{ field: 'numeroSerie', message: mensagem }] },
    })));
    const { fixture } = montar();
    const tela: HTMLElement = fixture.nativeElement;
    tela.querySelectorAll<HTMLInputElement>('input[name="numeroSerie"]')[1].value = 'SN-42';
    tela.querySelector<HTMLButtonElement>('.series button')!.click();
    fixture.detectChanges();

    expect(tela.querySelector('.alerta[role="alert"]')?.textContent).toContain(mensagem);
    expect(vincularUnidades).not.toHaveBeenCalled();
  });

  it.each([STATUS_PEDIDO.ENVIADO, STATUS_PEDIDO.ENTREGUE])(
    'exibe as séries como texto após o envio (status %i)',
    (id) => {
      buscarPorId.mockReturnValue(of({
        ...PEDIDO,
        status: { id, nome: id === STATUS_PEDIDO.ENVIADO ? 'ENVIADO' : 'ENTREGUE' },
        itens: [{ ...DRONE, unidades: [...DRONE.unidades!, UNIDADE_NOVA] }],
      }));
      const { fixture } = montar();
      const tela: HTMLElement = fixture.nativeElement;

      expect(tela.querySelector('input[name="numeroSerie"]')).toBeNull();
      expect(tela.querySelector('.series button')).toBeNull();
      expect([...tela.querySelectorAll('.series li')].map((item) => item.textContent)).toEqual([
        'SN-41',
        'SN-42',
      ]);
    },
  );

  it('avança apenas pelo botão de pedido enviado, recarrega o status e mostra o aviso', () => {
    const resposta = new Subject<{ processados: number }>();
    simularRastreio.mockReturnValue(resposta);
    buscarPorId
      .mockReturnValueOnce(of(PEDIDO_ENVIADO))
      .mockReturnValueOnce(of({ ...PEDIDO, status: { id: STATUS_PEDIDO.ENTREGUE, nome: 'ENTREGUE' } }));
    const { fixture, botao } = montar();

    botao('Avançar rastreio')!.click();
    fixture.detectChanges();

    expect(simularRastreio).toHaveBeenCalledExactlyOnceWith(7);
    expect(botao('Avançar rastreio')?.disabled).toBe(true);
    expect(buscarPorId).toHaveBeenCalledExactlyOnceWith(7);

    resposta.next({ processados: 1 });
    resposta.complete();
    fixture.detectChanges();

    expect(buscarPorId.mock.calls).toEqual([[7], [7]]);
    expect(botao('Avançar rastreio')).toBeUndefined();
    expect(fixture.nativeElement.querySelector('h1').textContent).toContain('Entregue');
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain(
      'Rastreio avançado.',
    );
  });

  it('oculta o botão de rastreio quando o pedido ainda não foi enviado', () => {
    const { botao } = montar();

    expect(botao('Avançar rastreio')).toBeUndefined();
  });

  it('mostra o detalhe do Problem quando o avanço do rastreio falha', () => {
    const detail = 'O pedido já foi entregue.';
    buscarPorId.mockReturnValue(of(PEDIDO_ENVIADO));
    simularRastreio.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 409, error: { detail } })),
    );
    const { fixture, botao } = montar();

    botao('Avançar rastreio')!.click();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain(detail);
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toBe('');
    expect(botao('Avançar rastreio')?.disabled).toBe(false);
  });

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
    const resposta = new Subject<{ processados: number }>();
    consultarNfe.mockReturnValue(resposta);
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

    expect(consultarNfe).toHaveBeenCalledExactlyOnceWith();
    expect(notasFiscais).toHaveBeenCalledExactlyOnceWith(7);
    expect(botao('Atualizar')?.disabled).toBe(true);

    resposta.next({ processados: 1 });
    resposta.complete();
    fixture.detectChanges();

    expect(notasFiscais.mock.calls).toEqual([[7], [7]]);
    botao('DANFE')!.click();
    botao('XML')!.click();
    expect(arquivo.mock.calls).toEqual([['/notas-fiscais/9/danfe'], ['/notas-fiscais/9/xml']]);
  });

  it('exibe a nota de venda mais recente e permite reemitir quando ela é rejeitada', () => {
    const anterior = { ...nota('REJEITADA'), id: 8 };
    const rejeitada = nota('REJEITADA');
    const nova = { ...nota('PROCESSANDO'), id: 10 };
    notasFiscais
      .mockReturnValueOnce(of([anterior, rejeitada]))
      .mockReturnValueOnce(of([nova, rejeitada, anterior]));
    emitirNotaFiscal.mockReturnValue(of(nova));
    const { fixture, acoes, botao } = montar();

    expect(fixture.componentInstance.notaVenda()?.id).toBe(rejeitada.id);
    expect(acoes.textContent).toContain('NF-e rejeitada');
    expect(botao('DANFE')).toBeUndefined();
    expect(botao('XML')).toBeUndefined();
    expect(botao('Atualizar')).toBeUndefined();
    botao('Emitir NF-e')!.click();
    fixture.detectChanges();

    expect(emitirNotaFiscal).toHaveBeenCalledExactlyOnceWith(7);
    expect(notasFiscais.mock.calls).toEqual([[7], [7]]);
    expect(fixture.componentInstance.notaVenda()?.id).toBe(nova.id);
    expect(acoes.textContent).toContain('NF-e em processamento');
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

  it('leva o pedido pago para separação e depois libera o envio', () => {
    buscarPorId
      .mockReturnValueOnce(of(PEDIDO))
      .mockReturnValueOnce(of({ ...PEDIDO, status: { id: STATUS_PEDIDO.SEPARACAO, nome: 'SEPARACAO' } }));
    const fixture = TestBed.createComponent(PedidoDetalhe);
    fixture.detectChanges();
    const rodape = () => [...fixture.nativeElement.querySelectorAll('.actionbar button')] as HTMLButtonElement[];
    const separar = rodape().find((b) => b.textContent?.trim() === 'Iniciar separação');
    expect(rodape().find((b) => b.textContent?.trim() === 'Marcar como enviado')?.disabled).toBe(true);

    separar!.click();
    fixture.detectChanges();

    expect(alterarStatus).toHaveBeenCalledWith(7, STATUS_PEDIDO.SEPARACAO);
    const enviar = rodape().find((b) => b.textContent?.trim() === 'Marcar como enviado');
    expect(enviar?.disabled).toBe(false);
    expect(rodape().some((b) => b.textContent?.trim() === 'Iniciar separação')).toBe(false);
  });
});
