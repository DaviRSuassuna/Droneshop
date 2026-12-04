import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DashboardService } from '../../core/services/dashboard.service';
import { PedidoService } from '../../core/services/pedido.service';
import { FiltroDashboard, IndicadoresDashboard, VendaDia } from '../../core/models/dashboard.model';
import {
  EXIBICAO_STATUS_PEDIDO,
  PedidoListagem,
  STATUS_PEDIDO,
} from '../../core/models/pedido.model';

type Periodo = '30' | '7' | 'ano';

/** Quantos itens cada card mostra; o resto fica no atalho da lista completa. */
const ESTOQUE_NO_CARD = 5;
const PENDENTES_NO_CARD = 4;

/** Gráfico de vendas (protótipo admin/index.html): área útil do viewBox 760x240. */
const X0 = 44;
const X1 = 750;
const Y0 = 212;
const Y1 = 14;

/** Cores da rosca de receita por categoria, na ordem do protótipo (admin-fx.js, rosca). */
const CORES_CATEGORIA = ['#E8A86B', '#C9CDD3', '#6E7580', '#454B53', '#8A9099'];
const RAIO = 70;
const VOLTA = 2 * Math.PI * RAIO;
const FOLGA = 6;

const inteiro = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });
const duasCasas = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const umaCasa = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 1 });

/** Valor curto como no protótipo: "R$ 1,42 mi", "R$ 789 mil", "R$ 553". */
export function reaisCurto(v: number): string {
  if (Math.abs(v) >= 1_000_000) return `R$ ${duasCasas.format(v / 1_000_000)} mi`;
  if (Math.abs(v) >= 1_000) return `R$ ${inteiro.format(v / 1_000)} mil`;
  return `R$ ${inteiro.format(v)}`;
}

/** Escala "redonda" do eixo y: 4 faixas iguais que cobrem o maior valor. */
function passoEixo(maior: number): number {
  const bruto = Math.max(maior, 1) / 4;
  const ordem = Math.pow(10, Math.floor(Math.log10(bruto)));
  const f = bruto / ordem;
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * ordem;
}

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard implements OnInit {
  private readonly dashboardService = inject(DashboardService);
  private readonly pedidoService = inject(PedidoService);
  private readonly destroyRef = inject(DestroyRef);

  readonly periodos: { rotulo: string; valor: Periodo }[] = [
    { rotulo: 'Últimos 30 dias', valor: '30' },
    { rotulo: 'Últimos 7 dias', valor: '7' },
    { rotulo: 'Este ano', valor: 'ano' },
  ];

  readonly periodo = signal<Periodo>('30');
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly dados = signal<IndicadoresDashboard | null>(null);
  /** Fila de pedidos aguardando pagamento, sem período (GET /pedidos?idStatus=1). */
  readonly pendentes = signal<PedidoListagem[]>([]);
  readonly totalPendentes = signal(0);
  readonly metrica = signal<'receita' | 'pedidos'>('receita');
  readonly exportando = signal(false);
  /** Dia sob o ponteiro no gráfico (leitura com linha guia e balão). */
  readonly leitura = signal<number | null>(null);
  /** Categoria destacada na rosca ao passar o mouse na legenda. */
  readonly categoriaAtiva = signal<number | null>(null);
  /** 0 a 1: os números dos indicadores contam até o valor ao abrir (admin-fx.js, contarKpis). */
  private readonly contagem = signal(0);
  private quadro = 0;

  readonly rotuloPeriodo = computed(
    () => this.periodos.find((p) => p.valor === this.periodo())?.rotulo ?? '',
  );

  private readonly dias = computed<VendaDia[]>(() => this.dados()?.vendasPorDia ?? []);

  /** Indicadores do topo: valor (contando), unidade, variação e minigráfico. */
  readonly kpis = computed(() => {
    const d = this.dados();
    if (!d) return [];
    const e = this.contagem();
    const fat = d.faturamento * e;
    const c = d.comparacao;
    const grande = d.faturamento >= 1_000_000;
    return [
      {
        rotulo: 'Vendas no período',
        valor: grande ? `R$ ${duasCasas.format(fat / 1_000_000)}` : `R$ ${inteiro.format(fat)}`,
        unidade: grande ? 'mi' : '',
        variacao: c?.variacaoFaturamento ?? null,
        nota: c ? `vs. ${this.rotuloAnterior()}` : '',
        spark: this.spark(this.serie((g) => g.reduce((s, x) => s + x.faturamento, 0))),
      },
      {
        rotulo: 'Pedidos',
        valor: inteiro.format(Math.round(d.quantidadePedidos * e)),
        unidade: '',
        variacao: c?.variacaoPedidos ?? null,
        nota: `${this.totalAguardando()} aguardando ação`,
        spark: this.spark(this.serie((g) => g.reduce((s, x) => s + x.quantidadePedidos, 0))),
      },
      {
        rotulo: 'Ticket médio',
        valor: `R$ ${inteiro.format(d.ticketMedio * e)}`,
        unidade: '',
        variacao: c?.variacaoTicketMedio ?? null,
        nota: '',
        spark: this.spark(
          this.serie((g) => {
            const q = g.reduce((s, x) => s + x.quantidadePedidos, 0);
            return q ? g.reduce((s, x) => s + x.faturamento, 0) / q : 0;
          }),
        ),
      },
    ];
  });

  readonly estoqueBaixo = computed(() =>
    (this.dados()?.estoqueBaixo ?? []).slice(0, ESTOQUE_NO_CARD).map((e) => ({
      ...e,
      nivel: e.estoqueMinimo > 0 ? Math.min(100, (e.disponivel / e.estoqueMinimo) * 100) : 0,
    })),
  );
  readonly estoqueRestante = computed(() =>
    Math.max(0, (this.dados()?.estoqueBaixo ?? []).length - ESTOQUE_NO_CARD),
  );

  /** Aguardando ação (PENDENTE, PAGO, SEPARACAO) vem da API; sem o campo, cai nos pendentes. */
  readonly aguardando = computed(() =>
    (this.dados()?.pedidosAguardandoAcao ?? this.pendentes()).slice(0, PENDENTES_NO_CARD),
  );
  readonly totalAguardando = computed(
    () => this.dados()?.quantidadeAguardandoAcao ?? this.totalPendentes(),
  );

  /** Barra de participação: o primeiro em âmbar e cheio, os outros proporcionais a ele. */
  readonly maisVendidos = computed(() => {
    const lista = this.dados()?.maisVendidos ?? [];
    const maior = Math.max(0.0001, ...lista.map((m) => m.participacao));
    return lista.map((m, i) => ({
      ...m,
      largura: (m.participacao / maior) * 100,
      primeiro: i === 0,
    }));
  });

  /** Rosca: um arco por categoria, com folga entre eles, mais a legenda com valores. */
  readonly categorias = computed(() => {
    let acumulado = 0;
    return (this.dados()?.receitaPorCategoria ?? []).map((c, i) => {
      const comprimento = (VOLTA * c.participacao) / 100;
      const arco = {
        ...c,
        cor: CORES_CATEGORIA[i % CORES_CATEGORIA.length],
        traco: Math.max(0, comprimento - FOLGA).toFixed(1),
        inicio: (-acumulado).toFixed(1),
      };
      acumulado += comprimento;
      return arco;
    });
  });
  readonly raio = RAIO;

  /** Gráfico de vendas: período atual (linha e área) e anterior (tracejado) na mesma escala. */
  readonly grafico = computed(() => {
    const dias = this.dias();
    const receita = this.metrica() === 'receita';
    const atual = dias.map((d) => (receita ? d.faturamento : d.quantidadePedidos));
    const anterior = dias.map((d) => (receita ? d.faturamentoAnterior : d.quantidadePedidosAnterior));
    const passo = passoEixo(Math.max(0, ...atual, ...anterior));
    const topo = passo * 4;
    const dx = dias.length > 1 ? (X1 - X0) / (dias.length - 1) : 0;
    const ponto = (n: number, i: number) => ({ x: X0 + i * dx, y: Y0 - (n / topo) * (Y0 - Y1) });
    const pa = atual.map(ponto);
    const pb = anterior.map(ponto);
    const linha = (p: { x: number; y: number }[]) =>
      p.map((q, i) => `${i ? 'L' : 'M'}${q.x.toFixed(1)} ${q.y.toFixed(1)}`).join(' ');
    const ultimo = pa[pa.length - 1];
    const area = pa.length
      ? `${linha(pa)} L${ultimo.x.toFixed(1)} ${Y0} L${X0} ${Y0} Z`
      : '';
    const eixoY = [0, 1, 2, 3, 4].map((k) => ({
      y: Y0 - (k / 4) * (Y0 - Y1),
      rotulo: receita && topo >= 1000 ? `${umaCasa.format((passo * k) / 1000)} k` : inteiro.format(passo * k),
    }));
    const n = dias.length;
    const indices = n ? [...new Set([0, 1, 2, 3, 4].map((k) => Math.round((k * (n - 1)) / 4)))] : [];
    const eixoX = indices.map((i) => ({ x: X0 + i * dx, rotulo: this.br(dias[i].data).slice(0, 5) }));
    return {
      vazio: !n,
      atual: linha(pa),
      anterior: linha(pb),
      area,
      ultimo,
      eixoY,
      eixoX,
      pontos: pa,
      pontosAnteriores: pb,
      valores: atual,
      valoresAnteriores: anterior,
    };
  });

  /** Balão da leitura: dia, valor e variação contra o mesmo dia do período anterior. */
  readonly balao = computed(() => {
    const i = this.leitura();
    const g = this.grafico();
    if (i === null || g.vazio || !g.pontos[i]) return null;
    const p = g.pontos[i];
    const v = g.valores[i];
    const ant = g.valoresAnteriores[i];
    const delta = ant > 0 ? ((v - ant) / ant) * 100 : null;
    const [a, m, d] = this.dias()[i].data.split('-').map(Number);
    const dia = new Date(a, m - 1, d)
      .toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' })
      .replace('.', '')
      .toUpperCase();
    return {
      x: p.x,
      y: p.y,
      anterior: g.pontosAnteriores[i],
      esquerda: (p.x / 760) * 100,
      topo: Math.max(0, p.y - 78),
      dia,
      valor:
        this.metrica() === 'receita'
          ? reaisCurto(v)
          : `${inteiro.format(v)} ${v === 1 ? 'pedido' : 'pedidos'}`,
      delta: delta === null ? '' : `${delta >= 0 ? '▲' : '▼'} ${umaCasa.format(Math.abs(delta))}%`,
      queda: delta !== null && delta < 0,
    };
  });

  ngOnInit(): void {
    this.carregar();
    this.carregarPendentes();
    this.destroyRef.onDestroy(() => cancelAnimationFrame(this.quadro));
  }

  carregarPendentes(): void {
    this.pedidoService
      .listar({ idStatus: STATUS_PEDIDO.PENDENTE }, 0, PENDENTES_NO_CARD)
      .subscribe({
        next: (res) => {
          this.pendentes.set(res.items ?? []);
          this.totalPendentes.set(res.totalItems ?? 0);
        },
        error: () => {
          this.pendentes.set([]);
          this.totalPendentes.set(0);
        },
      });
  }

  carregar(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.dashboardService.buscar(this.filtro()).subscribe({
      next: (d) => {
        this.dados.set(d);
        this.carregando.set(false);
        this.contar();
      },
      error: () => {
        this.erro.set('Erro ao carregar os indicadores.');
        this.carregando.set(false);
      },
    });
  }

  aoMudarPeriodo(valor: string): void {
    this.periodo.set(valor as Periodo);
    this.carregar();
  }

  exportar(): void {
    this.exportando.set(true);
    this.dashboardService.exportar(this.filtro()).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'vendas-por-dia.csv';
        a.click();
        URL.revokeObjectURL(url);
        this.exportando.set(false);
      },
      error: () => {
        this.erro.set('Não foi possível exportar o relatório.');
        this.exportando.set(false);
      },
    });
  }

  /** Ponteiro sobre o gráfico: acha o dia mais próximo da posição x. */
  lerGrafico(evento: PointerEvent, svg: Element): void {
    const g = this.grafico();
    if (g.vazio) return;
    const r = svg.getBoundingClientRect();
    const x = ((evento.clientX - r.left) / r.width) * 760;
    let melhor = 0;
    g.pontos.forEach((p, i) => {
      if (Math.abs(p.x - x) < Math.abs(g.pontos[melhor].x - x)) melhor = i;
    });
    this.leitura.set(melhor);
  }

  variacao(v: number | null): string {
    if (v === null) return '';
    return `${v >= 0 ? '▲ +' : '▼ −'}${umaCasa.format(Math.abs(v))}%`;
  }

  curto(v: number | null | undefined): string {
    return reaisCurto(v ?? 0);
  }

  inteiro(v: number): string {
    return inteiro.format(v);
  }

  rotuloStatus(id: number): string {
    return EXIBICAO_STATUS_PEDIDO[id]?.rotulo ?? '';
  }

  corStatus(id: number): string {
    return EXIBICAO_STATUS_PEDIDO[id]?.cor ?? 'var(--mute)';
  }

  /** "há 2 dias", "há 18 h", "há 5 min", como no protótipo. */
  ha(data: string): string {
    const min = Math.max(0, Math.round((Date.now() - new Date(data).getTime()) / 60000));
    if (min < 60) return `há ${min} min`;
    const h = Math.round(min / 60);
    if (h < 24) return `há ${h} h`;
    const d = Math.round(h / 24);
    return `há ${d} ${d === 1 ? 'dia' : 'dias'}`;
  }

  private rotuloAnterior(): string {
    switch (this.periodo()) {
      case '7':
        return '7 dias anteriores';
      case 'ano':
        return 'mesmo período do ano anterior';
      default:
        return '30 dias anteriores';
    }
  }

  /** Agrupa os dias em até 14 pontos para o minigráfico não virar ruído. */
  private serie(valor: (grupo: VendaDia[]) => number): number[] {
    const dias = this.dias();
    if (!dias.length) return [];
    const tamanho = Math.max(1, Math.ceil(dias.length / 14));
    const out: number[] = [];
    for (let i = 0; i < dias.length; i += tamanho) out.push(valor(dias.slice(i, i + tamanho)));
    return out;
  }

  /** Caminho do minigráfico (viewBox 180x28), como o spark do protótipo. */
  private spark(v: number[]): string {
    if (v.length < 2) return '';
    const min = Math.min(...v);
    const amp = Math.max(...v) - min || 1;
    const dx = 180 / (v.length - 1);
    return v
      .map((n, i) => `${i ? 'L' : 'M'}${(i * dx).toFixed(1)} ${(26 - ((n - min) / amp) * 24).toFixed(1)}`)
      .join(' ');
  }

  /** Conta de 0 até o valor em 1,4 s, com saída suave (admin-fx.js, contarKpis). */
  private contar(): void {
    cancelAnimationFrame(this.quadro);
    const t0 = performance.now() + 200;
    const passo = (t: number) => {
      const p = Math.max(0, Math.min(1, (t - t0) / 1400));
      this.contagem.set(1 - Math.pow(1 - p, 4));
      if (p < 1) this.quadro = requestAnimationFrame(passo);
    };
    this.contagem.set(0);
    this.quadro = requestAnimationFrame(passo);
  }

  /** 30 dias é o padrão da API, então vai sem datas; os outros períodos terminam hoje. */
  private filtro(): FiltroDashboard {
    const hoje = new Date();
    switch (this.periodo()) {
      case '7':
        return {
          dataInicio: this.iso(new Date(hoje.getFullYear(), hoje.getMonth(), hoje.getDate() - 7)),
          dataFim: this.iso(hoje),
        };
      case 'ano':
        return { dataInicio: `${hoje.getFullYear()}-01-01`, dataFim: this.iso(hoje) };
      default:
        return {};
    }
  }

  private iso(d: Date): string {
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const dd = String(d.getDate()).padStart(2, '0');
    return `${d.getFullYear()}-${mm}-${dd}`;
  }

  /** AAAA-MM-DD -> DD/MM/AAAA sem passar por Date (evita o deslocamento de fuso). */
  private br(data: string): string {
    const [a, m, d] = data.split('-');
    return `${d}/${m}/${a}`;
  }
}
