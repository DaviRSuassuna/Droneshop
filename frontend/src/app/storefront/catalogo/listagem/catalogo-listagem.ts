import { Component, computed, effect, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import {
  FiltroProdutosLoja,
  FiltrosLoja,
  OpcaoFiltro,
  ProdutoLojaItem,
} from '../../../core/models/loja.model';
import { LojaService } from '../../../core/services/loja.service';
import { Pcard } from '../pcard/pcard';

type Tipo = 'DRONE' | 'ACESSORIO';

/** Grupo de filtro do protótipo: parâmetro da URL, rótulo e o prefixo da etiqueta ("Marca: Aerion"). */
interface Grupo {
  chave: 'marca' | 'subcategoria' | 'alcance' | 'autonomia' | 'anac' | 'compativel' | 'disponibilidade';
  rotulo: string;
  prefixo: string;
  opcoes: OpcaoFiltro[];
}

const PRECO = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });

const POR_PAGINA = 9;

/**
 * Drones e Acessórios (protótipo 02: drones.html e acessorios.html). As páginas filtram por
 * tipo, não por categoria (D39). Os grupos e as contagens vêm de /loja/filtros; filtros e página
 * ficam na URL (?marca=&subcategoria=&alcance=&autonomia=&anac=&compativel=&disponibilidade=&ordem=&page=).
 */
@Component({
  selector: 'app-catalogo-listagem',
  imports: [RouterLink, Pcard],
  templateUrl: './catalogo-listagem.html',
})
export class CatalogoListagem {
  private readonly loja = inject(LojaService);
  private readonly rota = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly tipo: Tipo = this.rota.snapshot.data['tipo'] ?? 'DRONE';
  readonly titulo = this.tipo === 'DRONE' ? 'Drones' : 'Acessórios';
  readonly nota =
    this.tipo === 'DRONE'
      ? 'Todos os drones têm 12 meses de garantia e orientação para o registro SISANT.'
      : 'Todos os acessórios são testados pela Aeria e têm garantia de 12 meses.';


  private readonly query = toSignal(this.rota.queryParamMap.pipe(map((q) => q)), {
    initialValue: this.rota.snapshot.queryParamMap,
  });

  readonly filtro = computed<FiltroProdutosLoja>(() => {
    const q = this.query();
    const numero = (k: string) => (q.get(k) ? Number(q.get(k)) : null);
    return {
      tipo: this.tipo,
      marca: q.get('marca') ?? undefined,
      subcategoria: q.get('subcategoria') ?? undefined,
      nome: q.get('q') ?? undefined,
      autonomiaMin: numero('autonomiaMin'),
      alcanceMin: numero('alcanceMin'),
      precoMin: numero('precoMin'),
      precoMax: numero('precoMax'),
      ordem: (q.get('ordem') as FiltroProdutosLoja['ordem']) ?? '',
      alcance: q.get('alcance') ?? undefined,
      autonomia: q.get('autonomia') ?? undefined,
      anac: q.get('anac') ?? undefined,
      compativel: q.get('compativel') ?? undefined,
      disponibilidade: (q.get('disponibilidade') as FiltroProdutosLoja['disponibilidade']) ?? undefined,
    };
  });
  readonly pagina = computed(() => Number(this.query().get('page') ?? 0));

  readonly produtos = signal<ProdutoLojaItem[]>([]);
  readonly total = signal(0);
  readonly totalPaginas = signal(0);
  readonly facetas = signal<FiltrosLoja>({ marcas: [], preco: { min: null, max: null } });
  readonly filtrosAbertos = signal(false);

  /** Grupos na ordem do protótipo; drones e acessórios têm grupos diferentes. */
  readonly grupos = computed<Grupo[]>(() => {
    const f = this.facetas();
    const marcas = f.marcas.map((m) => ({ valor: m.slug, nome: m.nome, quantidade: m.quantidade }));
    const lista: Grupo[] =
      this.tipo === 'DRONE'
        ? [
            { chave: 'marca', rotulo: 'Marca', prefixo: 'Marca: ', opcoes: marcas },
            { chave: 'subcategoria', rotulo: 'Uso', prefixo: 'Uso: ', opcoes: f.subcategorias ?? [] },
            { chave: 'alcance', rotulo: 'Alcance de transmissão', prefixo: '', opcoes: f.alcance ?? [] },
            { chave: 'autonomia', rotulo: 'Autonomia de voo', prefixo: '', opcoes: f.autonomia ?? [] },
            { chave: 'anac', rotulo: 'Registro ANAC', prefixo: '', opcoes: f.anac ?? [] },
          ]
        : [
            { chave: 'subcategoria', rotulo: 'Tipo', prefixo: 'Tipo: ', opcoes: f.subcategorias ?? [] },
            { chave: 'compativel', rotulo: 'Compatível com', prefixo: 'Compatível: ', opcoes: f.compativeis ?? [] },
            { chave: 'disponibilidade', rotulo: 'Disponibilidade', prefixo: '', opcoes: f.disponibilidade ?? [] },
          ];
    return lista.filter((g) => g.opcoes.length);
  });
  readonly paginas = computed(() => Array.from({ length: this.totalPaginas() }, (_, i) => i));
  readonly exibindo = computed(() => {
    const inicio = this.pagina() * POR_PAGINA;
    return this.total()
      ? `Exibindo ${inicio + 1} a ${inicio + this.produtos().length} de ${this.total()}`
      : 'Nenhum produto encontrado';
  });

  /** Etiquetas dos filtros ativos ("Marca: Aerion", "Acima de 35 min"), com o parâmetro que o "×" tira. */
  readonly etiquetas = computed(() => {
    const q = this.query();
    const tags: { texto: string; chave: string }[] = [];
    for (const g of this.grupos()) {
      const v = q.get(g.chave);
      if (v) tags.push({ texto: g.prefixo + (g.opcoes.find((o) => o.valor === v)?.nome ?? v), chave: g.chave });
    }
    const f = this.filtro();
    if (f.alcanceMin) tags.push({ texto: `A partir de ${f.alcanceMin / 1000} km`, chave: 'alcanceMin' });
    if (f.autonomiaMin) tags.push({ texto: `A partir de ${f.autonomiaMin} min`, chave: 'autonomiaMin' });
    if (f.nome) tags.push({ texto: `Busca: ${f.nome}`, chave: 'q' });
    return tags;
  });

  constructor() {
    this.loja.buscarFiltros(undefined, this.tipo).subscribe((f) => this.facetas.set(f));
    effect(() => {
      this.loja.listarProdutos(this.filtro(), this.pagina(), POR_PAGINA).subscribe((p) => {
        this.produtos.set(p.items);
        this.total.set(p.totalItems);
        this.totalPaginas.set(p.totalPages);
      });
    });
  }

  /** "R$ 690" no campo de preço, como no protótipo; vazio mostra o limite da vitrine. */
  precoTexto(valor: number | null | undefined): string {
    return valor == null ? '' : `R$ ${PRECO.format(valor)}`;
  }

  marcado(chave: string, valor: string | number): boolean {
    return this.query().get(chave) === `${valor}`;
  }

  /** Cada grupo de filtro aceita um valor: marcar troca, desmarcar tira. */
  alternar(chave: string, valor: string | number): void {
    this.aplicar({ [chave]: this.marcado(chave, valor) ? null : valor });
  }

  tirar(chave: string): void {
    this.aplicar({ [chave]: null });
  }

  preco(chave: 'precoMin' | 'precoMax', texto: string): void {
    const valor = Number(texto.replace(/\D/g, ''));
    this.aplicar({ [chave]: valor || null });
  }

  ordenar(ordem: string): void {
    this.aplicar({ ordem: ordem || null });
  }

  limpar(e: Event): void {
    e.preventDefault();
    this.router.navigate([], { relativeTo: this.rota, queryParams: {} });
  }

  irPara(e: Event, page: number): void {
    e.preventDefault();
    if (page < 0 || page >= this.totalPaginas()) return;
    this.router.navigate([], {
      relativeTo: this.rota,
      queryParams: { page: page || null },
      queryParamsHandling: 'merge',
    });
  }

  private aplicar(params: Record<string, string | number | null>): void {
    this.router.navigate([], {
      relativeTo: this.rota,
      queryParams: { ...params, page: null },
      queryParamsHandling: 'merge',
    });
  }
}
