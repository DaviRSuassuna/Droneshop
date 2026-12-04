import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Observable, concatMap, from, of, toArray } from 'rxjs';
import { METODO_PAGAMENTO, RESOLUCAO_DEVOLUCAO } from '../../../core/models/compra.model';
import {
  EXIBICAO_STATUS_PEDIDO,
  HistoricoStatusPedido,
  NotaFiscal,
  Pedido,
  PedidoListagem,
  Rastreio,
  STATUS_PEDIDO,
} from '../../../core/models/pedido.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { reais } from '../../../core/utils/moeda';
import { AccountMenu } from '../../../layout/storefront/account-menu/account-menu';
import { ContaSessao } from '../conta-sessao';

/** Classe do selo de status, como no protótipo (st ok / info / warn). */
function tom(id: number): string {
  if (id === STATUS_PEDIDO.ENTREGUE || id === STATUS_PEDIDO.PAGO) return 'ok';
  if (
    id === STATUS_PEDIDO.CANCELADO ||
    id === STATUS_PEDIDO.EM_DEVOLUCAO ||
    id === STATUS_PEDIDO.PENDENTE
  )
    return 'warn';
  return 'info';
}

/** Etapas da linha do tempo do protótipo (conta-pedidos.html), na ordem do fluxo do pedido. */
const ETAPAS: { status: number; rotulo: string }[] = [
  { status: STATUS_PEDIDO.PENDENTE, rotulo: 'Pedido confirmado' },
  { status: STATUS_PEDIDO.PAGO, rotulo: 'Pagamento aprovado' },
  { status: STATUS_PEDIDO.SEPARACAO, rotulo: 'Em separação' },
  { status: STATUS_PEDIDO.ENVIADO, rotulo: 'Enviado' },
  { status: STATUS_PEDIDO.ENTREGUE, rotulo: 'Entregue' },
];

/**
 * "Minha conta > Meus pedidos" (#29, protótipo 02 conta-pedidos.html): lista, rastreio (#31),
 * notas (#35), pagar o pendente (#27) e pedir devolução do entregue (#37).
 */
@Component({
  selector: 'app-conta-pedidos',
  imports: [AccountMenu, RouterLink, DatePipe],
  providers: [ContaSessao],
  templateUrl: './conta-pedidos.html',
  styleUrl: './conta-pedidos.scss',
})
export class ContaPedidos implements OnInit {
  protected readonly sessao = inject(ContaSessao);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly carrinhos = inject(CarrinhoService);
  private readonly router = inject(Router);

  protected readonly reais = reais;
  protected readonly tom = tom;
  protected readonly exibicao = EXIBICAO_STATUS_PEDIDO;

  readonly lista = signal<PedidoListagem[]>([]);
  readonly total = signal(0);
  readonly atual = signal<Pedido | null>(null);
  readonly rastreio = signal<Rastreio | null>(null);
  readonly notas = signal<NotaFiscal[]>([]);
  readonly historico = signal<HistoricoStatusPedido[]>([]);
  /** Filtro de período do protótipo: '12m' (últimos 12 meses) ou um ano. */
  readonly periodo = signal<string>('12m');

  readonly anos = computed(() =>
    [...new Set(this.lista().map((p) => p.dataCadastro.slice(0, 4)))].sort().reverse(),
  );
  readonly filtrados = computed(() => {
    const p = this.periodo();
    if (p !== '12m') return this.lista().filter((o) => o.dataCadastro.startsWith(p));
    const limite = new Date();
    limite.setFullYear(limite.getFullYear() - 1);
    return this.lista().filter((o) => new Date(o.dataCadastro) >= limite);
  });

  /**
   * Linha do tempo: etapas já passadas com a data do histórico, a atual em destaque e as próximas
   * com a previsão pelo prazo da entrega. Cancelado ou devolução encerram a linha onde pararam.
   */
  readonly linhaDoTempo = computed(() => {
    const p = this.atual();
    if (!p) return [];
    const quando = new Map<number, string>();
    for (const h of this.historico()) quando.set(h.statusNovo.id, h.dataCadastro);
    const fim = this.dataBr(this.previsaoEntrega() ?? '');
    const atualIdx = ETAPAS.findIndex((e) => e.status === p.status.id);
    const eventos = this.rastreio()?.eventos ?? [];
    const ultimoEvento = eventos[eventos.length - 1];
    const linhas = ETAPAS.map((e, i) => {
      const data = quando.get(e.status);
      const estado = atualIdx === -1 ? (data ? 'done' : 'todo') : i < atualIdx ? 'done' : i === atualIdx ? 'now' : 'todo';
      let detalhe = data ? this.dataHora(data) : '';
      if (e.status === STATUS_PEDIDO.ENVIADO && ultimoEvento && estado === 'now')
        detalhe = `${ultimoEvento.descricao}${ultimoEvento.localizacao ? ' · ' + ultimoEvento.localizacao : ''}`;
      if (!data && estado === 'todo' && fim)
        detalhe = e.status === STATUS_PEDIDO.ENTREGUE ? `previsto para ${fim}` : '';
      return { rotulo: e.rotulo, estado, detalhe };
    });
    if (atualIdx === -1) {
      const data = quando.get(p.status.id);
      return [
        ...linhas.filter((l) => l.estado === 'done'),
        {
          rotulo: this.exibicao[p.status.id]?.rotulo ?? p.status.nome,
          estado: 'now',
          detalhe: data ? this.dataHora(data) : '',
        },
      ];
    }
    return linhas;
  });

  /** Data do pedido + prazo congelado da entrega (dias corridos, aproximação da previsão). */
  readonly previsaoEntrega = computed(() => {
    const p = this.atual();
    if (!p?.entrega || !p.dataCadastro) return null;
    const d = new Date(p.dataCadastro);
    d.setDate(d.getDate() + p.entrega.prazoCongeladoDias);
    return d.toISOString().slice(0, 10);
  });
  readonly formaPagamento = computed(() => {
    const p = this.atual();
    const m = p?.metodoPagamento?.nome;
    const nome = m === 'PIX' ? 'Pix' : m === 'BOLETO' ? 'Boleto' : m === 'CARTAO' ? 'Cartão' : (m ?? '');
    if (!nome) return '';
    const n = p?.parcelas ?? 1;
    return `${nome} · ${n > 1 ? `${n}× sem juros` : 'à vista'}`;
  });
  readonly mensagem = signal<{ texto: string; ok: boolean } | null>(null);
  readonly iniciandoPagamento = signal(false);

  readonly emAndamento = computed(
    () =>
      this.lista().filter(
        (p) =>
          p.status.id !== STATUS_PEDIDO.ENTREGUE &&
          p.status.id !== STATUS_PEDIDO.CANCELADO &&
          p.status.id !== STATUS_PEDIDO.DEVOLVIDO,
      ).length,
  );
  readonly pendente = computed(() => this.atual()?.status.id === STATUS_PEDIDO.PENDENTE);
  readonly entregue = computed(() => this.atual()?.status.id === STATUS_PEDIDO.ENTREGUE);

  ngOnInit(): void {
    this.sessao.carregar();
    this.pedidos.listar(0, 50).subscribe((pg) => {
      this.lista.set(pg.items);
      this.total.set(pg.totalItems);
      if (pg.items[0]) this.abrir(pg.items[0].id);
    });
  }

  abrir(id: number): void {
    this.mensagem.set(null);
    this.historico.set([]);
    this.pedidos.historico(id).subscribe({ next: (h) => this.historico.set(h), error: () => this.historico.set([]) });
    this.pedidos.buscar(id).subscribe((p) => this.atual.set(p));
    this.pedidos.rastreio(id).subscribe((r) => this.rastreio.set(r));
    this.pedidos.notas(id).subscribe((n) => this.notas.set(n));
  }

  pagar(): void {
    const p = this.atual();
    if (!p || !this.pendente() || this.iniciandoPagamento()) return;
    this.iniciandoPagamento.set(true);
    this.mensagem.set(null);
    const erroPagamento = (e: HttpErrorResponse) => {
      this.iniciandoPagamento.set(false);
      this.mensagem.set({ texto: this.texto(e), ok: false });
    };
    if (p.metodoPagamento?.id === METODO_PAGAMENTO.FATURAMENTO_PJ) {
      this.pedidos.pagar(p.id, { idMetodo: METODO_PAGAMENTO.FATURAMENTO_PJ }).subscribe({
        next: () => {
          this.iniciandoPagamento.set(false);
          this.abrir(p.id);
          this.mensagem.set({
            texto: 'Pagamento gerado. Assim que for aprovado, o pedido segue.',
            ok: true,
          });
        },
        error: erroPagamento,
      });
      return;
    }
    this.pedidos.iniciarCheckoutPro(p.id).subscribe({
      next: ({ urlPagamento }) => window.location.assign(urlPagamento),
      error: erroPagamento,
    });
  }

  devolver(): void {
    const p = this.atual();
    if (!p) return;
    this.pedidos
      .solicitarDevolucao({
        idPedido: p.id,
        idResolucao: RESOLUCAO_DEVOLUCAO.REEMBOLSO,
        motivo: 'Arrependimento',
        itens: p.itens.map((i) => ({ idItemPedido: i.id, quantidade: i.quantidade })),
      })
      .subscribe({
        next: () =>
          this.mensagem.set({ texto: 'Devolução solicitada. Acompanhe pelo e-mail.', ok: true }),
        error: (e: HttpErrorResponse) => this.mensagem.set({ texto: this.texto(e), ok: false }),
      });
  }

  baixar(caminho: string): void {
    this.pedidos.arquivo(caminho).subscribe((blob) => {
      const url = URL.createObjectURL(blob);
      window.open(url, '_blank', 'noopener');
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    });
  }

  /** "Falcon X2 Pro + 2 acessórios": o primeiro item e quantos outros vieram. */
  resumoItens(o: PedidoListagem): string {
    const itens = o.itens ?? [];
    if (!itens.length) return '';
    if (itens.length === 1) return itens[0].nome;
    if (itens.length === 2) return `${itens[0].nome} + ${itens[1].nome}`;
    return `${itens[0].nome} + ${itens.length - 1} itens`;
  }

  aguardandoPagamento(o: PedidoListagem): boolean {
    return o.status.id === STATUS_PEDIDO.PENDENTE;
  }

  finalizado(o: PedidoListagem): boolean {
    return o.status.id === STATUS_PEDIDO.ENTREGUE;
  }

  cancelado(o: PedidoListagem): boolean {
    return o.status.id === STATUS_PEDIDO.CANCELADO || o.status.id === STATUS_PEDIDO.DEVOLVIDO;
  }

  /** Abre o pedido e baixa a DANFE da primeira nota, se houver. */
  notaFiscal(e: Event, id: number): void {
    e.preventDefault();
    this.abrir(id);
    this.pedidos.notas(id).subscribe((n) => {
      if (n[0]) this.baixar(n[0].danfeUrl);
      else this.mensagem.set({ texto: 'A nota fiscal sai quando o pedido é faturado.', ok: false });
    });
  }

  rastrear(e: Event, id: number): void {
    e.preventDefault();
    this.abrir(id);
    document.getElementById('rastreio')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  /** Põe de novo na sacola os itens do pedido e abre o carrinho. */
  comprarDeNovo(e: Event, o: PedidoListagem): void {
    e.preventDefault();
    const itens = o.itens ?? [];
    const inicio: Observable<unknown> = this.carrinhos.token() ? of(null) : this.carrinhos.criar();
    inicio
      .pipe(
        concatMap(() => from(itens)),
        concatMap((i) => this.carrinhos.adicionar(i.idProduto, i.quantidade)),
        toArray(),
      )
      .subscribe({
        next: () => void this.router.navigateByUrl('/carrinho'),
        error: (err: HttpErrorResponse) => this.mensagem.set({ texto: this.texto(err), ok: false }),
      });
  }

  dataBr(iso: string): string {
    if (!iso) return '';
    const [, m, d] = iso.slice(0, 10).split('-');
    return `${d}/${m}`;
  }

  private dataHora(iso: string): string {
    const d = new Date(iso);
    const dd = String(d.getDate()).padStart(2, '0');
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const hh = String(d.getHours()).padStart(2, '0');
    const mi = String(d.getMinutes()).padStart(2, '0');
    return `${dd}/${mm}/${d.getFullYear()} · ${hh}:${mi}`;
  }

  copiar(codigo: string): void {
    void navigator.clipboard?.writeText(codigo);
  }

  private texto(e: HttpErrorResponse): string {
    const p = e.error as ProblemDetail | null;
    return p?.errors?.[0]?.message ?? p?.detail ?? 'Não foi possível concluir. Tente novamente.';
  }
}
