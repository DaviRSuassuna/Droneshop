import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, concatMap, EMPTY, finalize, from, Observable, of, tap, toArray } from 'rxjs';
import { EstoqueService } from '../../../core/services/estoque.service';
import { NotaFiscalArquivoService } from '../../../core/services/nota-fiscal-arquivo.service';
import { PedidoService } from '../../../core/services/pedido.service';
import {
  EXIBICAO_STATUS_PEDIDO,
  HistoricoStatusPedido,
  ItemPedido,
  NotaFiscal,
  ORIGEM_REGISTRO,
  Pedido,
  SITUACAO_NOTA_FISCAL,
  STATUS_PEDIDO,
  TIPO_ORIGEM_NOTA,
  UnidadeDoItemPedido,
  podeMudarStatus,
} from '../../../core/models/pedido.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { formatarCpfOuCnpj } from '../../../core/utils/documentos';
import { abrirArquivo, detalheErroArquivo } from '../../../shared/arquivo';
import { ImpressaoService } from '../../../core/services/impressao.service';
import { CepPipe } from '../../../shared/pipes/cep.pipe';

/** Caminho normal do pedido, para mostrar as próximas etapas na linha do tempo. */
const FLUXO_NORMAL: readonly number[] = [
  STATUS_PEDIDO.PENDENTE,
  STATUS_PEDIDO.PAGO,
  STATUS_PEDIDO.SEPARACAO,
  STATUS_PEDIDO.ENVIADO,
  STATUS_PEDIDO.ENTREGUE,
];

/** Detalhe do pedido no admin. Rastreio chega com a entrega (#31); etiqueta local usa o endereço congelado. */
@Component({
  selector: 'app-pedido-detalhe',
  imports: [RouterLink, DatePipe, CepPipe],
  templateUrl: './pedido-detalhe.html',
  styleUrl: './pedido-detalhe.scss',
})
export class PedidoDetalhe implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly pedidoService = inject(PedidoService);
  private readonly estoqueService = inject(EstoqueService);
  private readonly arquivoNota = inject(NotaFiscalArquivoService);
  private readonly impressao = inject(ImpressaoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly rascunhosSeries = signal(new Map<number, string[]>());

  protected readonly situacaoNota = SITUACAO_NOTA_FISCAL;
  protected readonly formatarCpfOuCnpj = formatarCpfOuCnpj;
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly pedido = signal<Pedido | null>(null);
  readonly historico = signal<HistoricoStatusPedido[]>([]);
  readonly erroHistorico = signal(false);
  readonly salvando = signal(false);
  protected readonly salvandoSeries = signal(false);
  protected readonly podeEditarSeries = computed(() => {
    const status = this.pedido()?.status.id;
    return status === STATUS_PEDIDO.PAGO || status === STATUS_PEDIDO.SEPARACAO;
  });
  protected readonly podeExibirSeries = computed(() => {
    const status = this.pedido()?.status.id;
    return status === STATUS_PEDIDO.ENVIADO || status === STATUS_PEDIDO.ENTREGUE;
  });
  readonly erroAcao = signal<string | null>(null);
  protected readonly avancandoRastreio = signal(false);
  protected readonly avisoRastreio = signal<string | null>(null);
  protected readonly podeAvancarRastreio = computed(
    () => this.pedido()?.status.id === STATUS_PEDIDO.ENVIADO,
  );
  readonly notaVenda = signal<NotaFiscal | null | undefined>(undefined);
  readonly consultandoNota = signal(false);
  protected readonly podeEmitirNota = computed(() => {
    const nota = this.notaVenda();
    return nota === null || nota?.situacao.id === SITUACAO_NOTA_FISCAL.REJEITADA;
  });

  readonly podeCancelar = computed(() => this.permite(STATUS_PEDIDO.CANCELADO));
  readonly podeSeparar = computed(() => this.permite(STATUS_PEDIDO.SEPARACAO));
  readonly podeEnviar = computed(() => this.permite(STATUS_PEDIDO.ENVIADO));

  /** Etapas do caminho normal que ainda não aconteceram. */
  readonly proximasEtapas = computed(() => {
    const atual = this.pedido()?.status.id;
    const i = atual === undefined ? -1 : FLUXO_NORMAL.indexOf(atual);
    return i < 0 ? [] : FLUXO_NORMAL.slice(i + 1);
  });

  readonly subtotal = computed(() =>
    (this.pedido()?.itens ?? []).reduce((soma, i) => soma + Number(i.subtotal ?? 0), 0),
  );

  private readonly formatoMoeda = new Intl.NumberFormat('pt-BR', {
    style: 'currency',
    currency: 'BRL',
  });

  readonly gerandoEtiqueta = signal(false);

  imprimirEtiqueta(): void {
    const pedido = this.pedido();
    if (!pedido || this.gerandoEtiqueta()) return;
    this.gerandoEtiqueta.set(true);
    this.erroAcao.set(null);
    this.pedidoService.etiqueta(pedido.id).subscribe({
      next: (blob) => {
        this.gerandoEtiqueta.set(false);
        this.impressao.imprimirPdf('etiqueta-' + pedido.id + '.pdf', blob);
      },
      error: () => {
        this.gerandoEtiqueta.set(false);
        this.erroAcao.set(
          'Não foi possível gerar a etiqueta. Confira se o pedido tem endereço de entrega.',
        );
      },
    });
  }

  ngOnInit(): void {
    const id = Number(this.route.snapshot.paramMap.get('id'));
    if (!Number.isInteger(id) || id <= 0) {
      this.erro.set('Pedido não encontrado.');
      this.carregando.set(false);
      return;
    }
    this.carregar(id);
    this.atualizarNotas(id);
  }

  atualizarNotas(id: number): void {
    this.consultarNotas(this.pedidoService.notasFiscais(id));
  }

  consultarNotaFiscal(id: number): void {
    this.consultarNotas(
      this.pedidoService.consultarNfe().pipe(concatMap(() => this.pedidoService.notasFiscais(id))),
    );
  }

  avancarRastreio(id: number): void {
    if (!this.podeAvancarRastreio() || this.avancandoRastreio()) return;
    this.avancandoRastreio.set(true);
    this.avisoRastreio.set(null);
    this.erroAcao.set(null);
    this.pedidoService
      .simularRastreio(id)
      .pipe(
        tap(() => this.avisoRastreio.set('Rastreio avançado.')),
        concatMap(() => this.pedidoService.buscarPorId(id)),
        finalize(() => this.avancandoRastreio.set(false)),
      )
      .subscribe({
        next: (pedido) => {
          this.pedido.set(pedido);
          this.carregarHistorico(id);
        },
        error: (erro: HttpErrorResponse) => {
          const mensagem = this.avisoRastreio()
            ? 'Não foi possível recarregar o pedido.'
            : 'Não foi possível avançar o rastreio.';
          this.erroAcao.set(erro.error?.detail ?? mensagem);
        },
      });
  }

  emitirNotaFiscal(id: number): void {
    this.consultarNotas(
      this.pedidoService.emitirNotaFiscal(id).pipe(
        tap((nota) => this.notaVenda.set(nota)),
        concatMap(() => this.pedidoService.notasFiscais(id)),
      ),
    );
  }

  baixarNota(caminho: string): void {
    this.erroAcao.set(null);
    this.arquivoNota.arquivo(caminho).subscribe({
      next: abrirArquivo,
      error: async (erro: HttpErrorResponse) => {
        const texto = await detalheErroArquivo(erro, 'Não foi possível baixar o arquivo da NF-e.');
        this.erroAcao.set(texto);
      },
    });
  }

  cancelar(): void {
    const p = this.pedido();
    if (!p || !this.podeCancelar()) return;
    if (!confirm(`Cancelar o pedido #${p.numero}? Essa ação não pode ser desfeita.`)) return;
    this.mudarStatus(p.id, STATUS_PEDIDO.CANCELADO);
  }

  iniciarSeparacao(): void {
    const p = this.pedido();
    if (!p || !this.podeSeparar()) return;
    this.mudarStatus(p.id, STATUS_PEDIDO.SEPARACAO);
  }

  marcarComoEnviado(): void {
    const p = this.pedido();
    if (!p || !this.podeEnviar()) return;
    this.mudarStatus(p.id, STATUS_PEDIDO.ENVIADO);
  }

  protected seriesDoItem(item: ItemPedido): string[] {
    return (
      this.rascunhosSeries().get(item.id) ??
      Array.from({ length: item.quantidade }, (_, indice) => item.unidades?.[indice]?.numeroSerie ?? '')
    );
  }

  protected editarSerie(item: ItemPedido, indice: number, serie: string): void {
    const series = [...this.seriesDoItem(item)];
    series[indice] = serie;
    this.rascunhosSeries.update((rascunhos) => new Map(rascunhos).set(item.id, series));
  }

  protected salvarSeries(evento: Event, item: ItemPedido, formulario: HTMLFormElement): void {
    evento.preventDefault();
    const pedido = this.pedido();
    if (
      !pedido ||
      !item.exigeNumeroSerie ||
      !this.podeEditarSeries() ||
      this.salvando() ||
      this.salvandoSeries()
    ) return;

    const series = new FormData(formulario).getAll('numeroSerie').map((serie) => String(serie).trim());
    if (series.length !== item.quantidade || series.some((serie) => !serie)) {
      this.erroAcao.set('Informe o número de série de cada unidade.');
      return;
    }
    if (new Set(series.map((serie) => serie.toLowerCase())).size !== series.length) {
      this.erroAcao.set('Informe um número de série diferente para cada unidade.');
      return;
    }

    this.erroAcao.set(null);
    this.salvandoSeries.set(true);
    from(series)
      .pipe(
        concatMap((serie) => {
          const serieNormalizada = serie.toLowerCase();
          const vinculada = item.unidades?.find(
            (unidade) => unidade.numeroSerie.toLowerCase() === serieNormalizada,
          );
          return vinculada ? of(vinculada) : this.obterUnidade(item.produto.id, serie);
        }),
        toArray(),
        concatMap((unidades) =>
          this.pedidoService
            .vincularUnidades(pedido.id, item.id, unidades.map(({ id }) => id))
            .pipe(tap(() => this.atualizarSeries(item.id, unidades))),
        ),
        finalize(() => this.salvandoSeries.set(false)),
      )
      .subscribe({
        error: (erro: HttpErrorResponse) => {
          const problem: ProblemDetail | undefined = erro.error;
          this.erroAcao.set(
            problem?.errors?.map(({ message }) => message).join(' ') ||
              problem?.detail ||
              'Não foi possível salvar as séries.',
          );
        },
      });
  }

  private obterUnidade(idProduto: number, numeroSerie: string, page = 0): Observable<UnidadeDoItemPedido> {
    const serieNormalizada = numeroSerie.toLowerCase();
    return this.estoqueService.listarUnidadesDisponiveis(idProduto, numeroSerie, page).pipe(
      concatMap((resposta) => {
        const unidade = resposta.items.find(
          (item) => item.numeroSerie.toLowerCase() === serieNormalizada,
        );
        if (unidade) return of(unidade);
        if (page + 1 < resposta.totalPages) return this.obterUnidade(idProduto, numeroSerie, page + 1);
        return this.estoqueService.criarUnidade({ idProduto, numeroSerie });
      }),
    );
  }

  private atualizarSeries(idItem: number, unidades: UnidadeDoItemPedido[]): void {
    this.rascunhosSeries.update((rascunhos) => {
      const atualizados = new Map(rascunhos);
      atualizados.delete(idItem);
      return atualizados;
    });
    this.pedido.update((pedido) =>
      pedido && {
        ...pedido,
        itens: pedido.itens.map((item) => item.id === idItem ? { ...item, unidades } : item),
      },
    );
  }

  tituloEvento(h: HistoricoStatusPedido): string {
    return h.statusAnterior ? this.rotuloStatus(h.statusNovo.id) : 'Pedido criado';
  }

  /** Quem fez a mudança: o autor quando manual; sistema ou integração nos demais (D11). */
  responsavel(h: HistoricoStatusPedido): string {
    if (h.origem.id === ORIGEM_REGISTRO.MANUAL) return h.autor ? `por ${h.autor.nome}` : 'manual';
    return h.origem.id === ORIGEM_REGISTRO.INTEGRACAO ? 'integração' : 'sistema';
  }

  rotuloStatus(id: number): string {
    return EXIBICAO_STATUS_PEDIDO[id]?.rotulo ?? '';
  }

  corStatus(id: number): string {
    return EXIBICAO_STATUS_PEDIDO[id]?.cor ?? 'var(--mute)';
  }

  moeda(valor: number | null | undefined): string {
    return this.formatoMoeda.format(Number(valor ?? 0));
  }

  private permite(novo: number): boolean {
    const p = this.pedido();
    return !!p && !this.salvando() && !this.salvandoSeries() && podeMudarStatus(p.status.id, novo);
  }

  private consultarNotas(consulta: Observable<NotaFiscal[]>): void {
    if (this.consultandoNota()) return;
    this.consultandoNota.set(true);
    this.erroAcao.set(null);
    consulta.pipe(finalize(() => this.consultandoNota.set(false))).subscribe({
      next: (notas) => {
        const venda = notas.reduce<NotaFiscal | null>((maisRecente, nota) => {
          if (
            nota.tipoOrigem.id === TIPO_ORIGEM_NOTA.VENDA &&
            (!maisRecente || nota.id > maisRecente.id)
          ) {
            return nota;
          }
          return maisRecente;
        }, null);
        this.notaVenda.set(venda);
      },
      error: (erro: HttpErrorResponse) => {
        this.erroAcao.set(erro.error?.detail ?? 'Não foi possível concluir a ação da NF-e.');
      },
    });
  }

  private carregar(id: number): void {
    this.pedidoService.buscarPorId(id).subscribe({
      next: (p) => {
        this.rascunhosSeries.set(new Map());
        this.pedido.set(p);
        this.carregando.set(false);
        if (this.podeEditarSeries()) this.sugerirSeries(p);
      },
      error: (e: HttpErrorResponse) => {
        this.erro.set(e.status === 404 ? 'Pedido não encontrado.' : 'Erro ao carregar o pedido.');
        this.carregando.set(false);
      },
    });
    this.carregarHistorico(id);
  }

  private sugerirSeries(pedido: Pedido): void {
    const itensPorProduto = new Map<number, ItemPedido[]>();
    for (const item of pedido.itens) {
      if (!item.exigeNumeroSerie || (item.unidades?.length ?? 0) >= item.quantidade) continue;
      const idProduto = item.produto.id;
      const itens = itensPorProduto.get(idProduto) ?? [];
      itens.push(item);
      itensPorProduto.set(idProduto, itens);
    }

    for (const [idProduto, itens] of itensPorProduto) {
      const quantidade = itens.reduce(
        (total, item) => total + item.quantidade - (item.unidades?.length ?? 0),
        0,
      );
      this.estoqueService
        .listarUnidadesDisponiveisMaisAntigas(idProduto, quantidade)
        .pipe(catchError(() => EMPTY), takeUntilDestroyed(this.destroyRef))
        .subscribe(({ items }) => this.preencherSugestoes(idProduto, itens, items));
    }
  }

  private preencherSugestoes(
    idProduto: number,
    itens: ItemPedido[],
    unidades: UnidadeDoItemPedido[],
  ): void {
    const pedido = this.pedido();
    if (!pedido || !this.podeEditarSeries()) return;

    const usadas = new Set(
      pedido.itens
        .filter((item) => item.produto.id === idProduto)
        .flatMap((item) => this.seriesDoItem(item).map((serie) => serie.trim().toLowerCase())),
    );
    const sugestoes = unidades
      .map(({ numeroSerie }) => numeroSerie)
      .filter((serie) => !usadas.has(serie.toLowerCase()))
      .values();
    const rascunhos = new Map(this.rascunhosSeries());
    for (const item of itens) {
      if (!pedido.itens.includes(item)) continue;
      const vinculadas = item.unidades?.length ?? 0;
      rascunhos.set(
        item.id,
        this.seriesDoItem(item).map((serie, indice) =>
          indice < vinculadas || serie ? serie : (sugestoes.next().value ?? ''),
        ),
      );
    }
    this.rascunhosSeries.set(rascunhos);
  }

  private carregarHistorico(id: number): void {
    this.pedidoService.historico(id).subscribe({
      next: (h) => {
        this.historico.set(h);
        this.erroHistorico.set(false);
      },
      error: () => this.erroHistorico.set(true),
    });
  }

  private mudarStatus(id: number, idStatus: number): void {
    this.salvando.set(true);
    this.erroAcao.set(null);
    this.pedidoService.alterarStatus(id, idStatus).subscribe({
      next: () => {
        this.salvando.set(false);
        this.carregar(id);
      },
      error: (e: HttpErrorResponse) => {
        this.salvando.set(false);
        if (e.status === 409) {
          this.erroAcao.set(
            e.error?.detail ?? 'Essa mudança de status não é permitida para o pedido agora.',
          );
          // o status pode ter mudado em outra sessão
          this.carregar(id);
        } else {
          this.erroAcao.set(
            e.error?.detail ?? 'Não foi possível alterar o status. Tente novamente.',
          );
        }
      },
    });
  }
}
