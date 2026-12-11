import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Observable, of, switchMap } from 'rxjs';
import { Comparacao } from '../../core/models/comparacao.model';
import { ProdutoLojaItem } from '../../core/models/loja.model';
import { AvisoService } from '../../core/services/aviso.service';
import { CarrinhoService } from '../../core/services/carrinho.service';
import { LojaService } from '../../core/services/loja.service';
import { Desenho, TipoDesenho } from '../../shared/components/desenho/desenho';
import { BlurRevealDirective } from '../../shared/directives/blur-reveal.directive';
import { CardSpotlightDirective } from '../../shared/directives/card-spotlight.directive';
import { SpotlightDirective } from '../../shared/directives/spotlight.directive';
import { PopButtonDirective } from '../../shared/directives/pop-button.directive';
import { SorteioDirective } from '../../shared/directives/sorteio.directive';
import { PrecoPipe } from '../catalogo/preco.pipe';

/** Coluna do "Compare em segundos": barras relativas ao maior valor entre os três drones. */
interface ColunaComparativo {
  p: ProdutoLojaItem;
  autonomia: number | null;
  autonomiaPct: number;
  alcance: { valor: string; unidade: string } | null;
  alcancePct: number;
  video: { base: string; detalhe: string } | null;
}

interface Depoimento {
  nome: string;
  perfil: string;
  texto: string;
}

/**
 * Capa da loja (protótipo 02: index.html). A capa do Falcon X2 Pro é o lançamento fixo do
 * protótipo; a vitrine e o comparativo vêm da API (/loja/produtos e /loja/comparar) e "O que
 * você vai voar?" é o conteúdo do protótipo com os desenhos de linha. Efeitos só da capa: luz que segue o mouse, raios, drone em voo, borda
 * girando no botão principal e depoimentos rolando (styles/efeitos).
 */
@Component({
  selector: 'app-home',
  imports: [
    RouterLink,
    PrecoPipe,
    BlurRevealDirective,
    CardSpotlightDirective,
    SpotlightDirective,
    Desenho,
    SorteioDirective,
    PopButtonDirective,
  ],
  templateUrl: './home.html',
})
export class Home {
  private readonly loja = inject(LojaService);
  private readonly carrinho = inject(CarrinhoService);
  private readonly router = inject(Router);
  private readonly aviso = inject(AvisoService);

  readonly destaques = signal<ProdutoLojaItem[]>([]);
  /** Ficha dos três primeiros destaques (/loja/comparar?ids=), para as linhas do comparativo. */
  private readonly comparacao = signal<Comparacao | null>(null);
  /** Id do produto que está indo para o carrinho (desabilita o botão de sacola dele). */
  readonly adicionando = signal<number | null>(null);

  readonly comparar = computed<ColunaComparativo[]>(() => {
    const itens = this.destaques().slice(0, 3);
    const c = this.comparacao();
    const valor = (campo: string, id: number) => {
      const i = c ? c.produtos.findIndex((x) => x.id === id) : -1;
      return i < 0 ? null : (c!.specs.find((s) => s.campo === campo)?.valores[i] ?? null);
    };
    const numero = (v: unknown) => (typeof v === 'number' ? v : null);
    const autonomias = itens.map((p) => numero(valor('autonomiaMinutos', p.id)));
    const alcances = itens.map((p) => numero(valor('alcanceMetros', p.id)));
    const maxAutonomia = Math.max(0, ...autonomias.map((v) => v ?? 0));
    const maxAlcance = Math.max(0, ...alcances.map((v) => v ?? 0));
    const pct = (v: number | null, max: number) => (v && max ? Math.round((v / max) * 100) : 0);
    return itens.map((p, i) => ({
      p,
      autonomia: autonomias[i],
      autonomiaPct: pct(autonomias[i], maxAutonomia),
      alcance: distancia(alcances[i]),
      alcancePct: pct(alcances[i], maxAlcance),
      video: video(valor('resolucaoVideo', p.id)),
    }));
  });

  /** "O que você vai voar?" (protótipo: desenhos.js, variação A): texto, preço e contagem do protótipo. */
  readonly usos: {
    desenho: TipoDesenho;
    titulo: string;
    subcategoria: string;
    texto: string;
    aPartirDe: string | null;
    modelos: string;
  }[] = [
    {
      desenho: 'film',
      titulo: 'Filmagem e viagem',
      subcategoria: 'compactos-e-fpv',
      texto: 'Gimbal de 3 eixos e voos automáticos para filmar sem esforço.',
      aPartirDe: 'R$ 4.290',
      modelos: '31 modelos',
    },
    {
      desenho: 'insp',
      titulo: 'Inspeção',
      subcategoria: 'mapeamento-e-inspecao',
      texto: 'Térmica e zoom para achar o defeito antes de subir na torre.',
      aPartirDe: 'R$ 18.900',
      modelos: '12 modelos',
    },
    {
      desenho: 'map',
      titulo: 'Mapeamento',
      subcategoria: 'mapeamento-e-inspecao',
      texto: 'Rotas automáticas com RTK para ortomosaico e topografia.',
      aPartirDe: 'R$ 21.500',
      modelos: '9 modelos',
    },
    {
      desenho: 'agro',
      titulo: 'Agricultura',
      subcategoria: 'mapeamento-e-inspecao',
      texto: 'Pulverização e mapa de vigor por talhão, com suporte no campo.',
      aPartirDe: null,
      modelos: '7 modelos',
    },
  ];

  /** Depoimentos do protótipo (bloco J); viram dado da API quando houver avaliações. */
  readonly depoimentos: Depoimento[] = [
    {
      nome: 'Rafael M.',
      perfil: 'Videomaker · Palmas',
      texto:
        'O Falcon chegou em 2 dias e a imagem em 4K 60 é absurda. Atendimento me ajudou a escolher o kit certo.',
    },
    {
      nome: 'Juliana S.',
      perfil: 'Agrônoma',
      texto:
        'Usamos o Heron com RTK no mapeamento das fazendas. Precisão de centímetro, como prometido.',
    },
    {
      nome: 'Pedro A.',
      perfil: 'Iniciante',
      texto:
        'Comecei pelo Nimbus Mini, que não precisa de registro. Leve, estável e fácil de pilotar.',
    },
    {
      nome: 'Carla R.',
      perfil: 'Fotógrafa de casamentos',
      texto: 'O gimbal segura até com vento. Paguei no Pix com desconto e veio tudo certinho.',
    },
    {
      nome: 'Lucas T.',
      perfil: 'Piloto FPV',
      texto: 'O Vortex é rápido demais. Peças de reposição chegam rápido, isso faz diferença.',
    },
    {
      nome: 'Marina R.',
      perfil: 'Corretora de imóveis',
      texto: 'Fotos aéreas dos imóveis venderam mais rápido. Suporte respondeu no mesmo dia.',
    },
  ];
  readonly depoimentosInvertidos = [...this.depoimentos].reverse();

  constructor() {
    this.loja
      .listarProdutos({ tipo: 'DRONE', ordem: 'home' }, 0, 8)
      .subscribe((p) => {
        this.destaques.set(p.items);
        const ids = p.items.slice(0, 3).map((i) => i.id);
        if (ids.length) this.loja.comparar(null, ids).subscribe((c) => this.comparacao.set(c));
      });
  }

  iniciais(nome: string): string {
    return nome
      .split(' ')
      .map((p) => p[0])
      .join('');
  }

  /** Sacola do card (como no Pcard): põe 1 unidade, fica na página e avisa; se não der, abre o produto. */
  adicionar(idProduto: number, slug: string, nome: string): void {
    if (this.adicionando() !== null) return;
    this.adicionando.set(idProduto);
    const inicio: Observable<unknown> = this.carrinho.token() ? of(null) : this.carrinho.criar();
    inicio.pipe(switchMap(() => this.carrinho.adicionar(idProduto, 1))).subscribe({
      next: () => {
        this.adicionando.set(null);
        this.aviso.mostrar(`${nome} adicionado à sacola`);
      },
      error: () => {
        this.adicionando.set(null);
        void this.router.navigate(['/produto', slug]);
      },
    });
  }

  /** Setas da vitrine: passam um card por vez. */
  rolar(trilho: HTMLElement, sentido: number): void {
    const card = trilho.firstElementChild as HTMLElement | null;
    const passo = card ? card.getBoundingClientRect().width + 12 : trilho.clientWidth;
    trilho.scrollBy({ left: sentido * passo, behavior: 'smooth' });
  }
}

/** Alcance como no protótipo: "15 km", "500 m". */
function distancia(metros: number | null): { valor: string; unidade: string } | null {
  if (metros === null) return null;
  if (metros < 1000) return { valor: String(metros), unidade: 'm' };
  return { valor: (metros / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 }), unidade: 'km' };
}

/** "4K 60" vira 4K + "60 fps"; sem taxa, só a resolução. */
function video(v: unknown): { base: string; detalhe: string } | null {
  if (typeof v !== 'string' || !v.trim()) return null;
  const [base, fps] = v.trim().split(/\s+/, 2);
  return { base, detalhe: fps ? `${fps} fps` : '' };
}
