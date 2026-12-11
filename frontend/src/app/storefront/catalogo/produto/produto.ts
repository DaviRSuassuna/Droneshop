import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Meta, Title } from '@angular/platform-browser';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, catchError, finalize, of, switchMap } from 'rxjs';
import {
  MidiaLoja,
  ProdutoLojaDetalhe,
  ProdutoLojaItem,
  ProdutoLojaResumo,
} from '../../../core/models/loja.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { LojaService } from '../../../core/services/loja.service';
import { Comparar } from '../comparar/comparar';
import { AuthService } from '../../../core/services/auth.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { ListaDesejosService } from '../../../core/services/lista-desejos.service';
import { Pcard } from '../pcard/pcard';
import { Perguntas } from '../perguntas/perguntas';
import { Avaliacoes } from '../avaliacoes/avaliacoes';
import { PrecoPipe } from '../preco.pipe';
import { textoCondicoes } from '../../../core/utils/pagamento';
import { SorteioDirective } from '../../../shared/directives/sorteio.directive';

interface Linha {
  rotulo: string;
  valor: string;
}

const sim = (v: boolean | null | undefined, texto: string) => (v ? texto : null);

/**
 * Página do produto (protótipo 02: produto.html). As versões do grupo (D40) trocam de página
 * pelo slug; a galeria monta as fotos das mídias. Comparação (#44) e avaliações ficam de fora.
 */
@Component({
  selector: 'app-produto',
  imports: [RouterLink, Pcard, PrecoPipe, Comparar, Avaliacoes, Perguntas, SorteioDirective],
  templateUrl: './produto.html',
})
export class Produto {
  private readonly avisos = inject(AvisoService);
  /** "12× R$ 1.041 sem juros · R$ 11.874 no Pix" abaixo do preço (protótipo, #pinst). */
  readonly condicoes = textoCondicoes;

  private readonly loja = inject(LojaService);
  private readonly titulo = inject(Title);
  private readonly meta = inject(Meta);

  readonly produto = signal<ProdutoLojaDetalhe | null>(null);
  readonly naoEncontrado = signal(false);
  readonly compativeis = signal<ProdutoLojaResumo[]>([]);
  readonly fotoAtual = signal(0);
  readonly quantidade = signal(1);
  private readonly carrinho = inject(CarrinhoService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly desejos = inject(ListaDesejosService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly idsFavoritos = signal<ReadonlySet<number> | null>(null);
  readonly adicionando = signal(false);
  readonly erroCarrinho = signal<string | null>(null);
  readonly atualizandoFavoritos = signal(false);
  readonly erroFavoritos = signal<string | null>(null);
  readonly favorito = computed(() => {
    const id = this.produto()?.id;
    return id !== undefined && (this.idsFavoritos()?.has(id) ?? false);
  });

  readonly fotos = computed<MidiaLoja[]>(() => {
    const p = this.produto();
    if (!p) return [];
    const imagens = p.midias.filter((m) => m.tipo?.nome !== 'MANUAL' && !m.url.endsWith('.pdf'));
    if (imagens.length) return imagens;
    return p.imagemPrincipal
      ? [
          {
            id: 0,
            tipo: { id: 1, nome: 'IMAGEM' },
            url: p.imagemPrincipal,
            principal: true,
            ordem: 0,
            altText: p.nome,
          },
        ]
      : [];
  });
  readonly foto = computed(() => this.fotos()[this.fotoAtual()] ?? null);

  readonly ficha = computed(() => {
    const p = this.produto();
    if (!p) return [];
    const leituras = [
      { rotulo: 'Autonomia de voo', valor: p.autonomiaMinutos, unidade: 'min' },
      {
        rotulo: 'Alcance de transmissão',
        valor: p.alcanceMetros ? Math.round(p.alcanceMetros / 100) / 10 : null,
        unidade: 'km',
      },
      { rotulo: 'Velocidade máxima', valor: p.velocidadeMaximaKmh, unidade: 'km/h' },
      { rotulo: 'Peso de decolagem', valor: p.pesoGramas, unidade: 'g' },
    ];
    return leituras.filter((l) => l.valor !== null && l.valor !== undefined);
  });

  /** Legenda da miniatura ("vista frontal" em "Falcon X2 Pro, vista frontal"), como "Frente" no protótipo. */
  legenda(alt: string | null, i: number): string {
    const texto = alt?.includes(',') ? alt.slice(alt.lastIndexOf(',') + 1).trim() : '';
    return texto ? texto.charAt(0).toUpperCase() + texto.slice(1) : `Foto ${i + 1}`;
  }

  /** Rótulo da versão aberta dentro do grupo ("Pro"); null sem grupo. */
  readonly versaoAtual = computed(() => {
    const p = this.produto();
    if (!p?.grupo || p.grupo.versoes.length < 2) return null;
    return p.grupo.versoes.find((v) => v.slug === p.slug)?.rotulo ?? null;
  });

  readonly grupos = computed(() => {
    const p = this.produto();
    if (!p) return [];
    const grupo = (rotulo: string, linhas: (Linha | null)[]) => ({
      rotulo,
      linhas: linhas.filter((l): l is Linha => !!l && !!l.valor),
    });
    const l = (rotulo: string, valor: unknown, sufixo = '') =>
      valor === null || valor === undefined || valor === ''
        ? null
        : { rotulo, valor: `${valor}${sufixo}` };
    return [
      grupo('Estrutura e voo', [
        l('Peso', p.pesoGramas, ' g'),
        l('Dobrado', p.dimensoesDobrado),
        l('Autonomia', p.autonomiaMinutos, ' min'),
        l('Velocidade máx.', p.velocidadeMaximaKmh, ' km/h'),
      ]),
      grupo('Câmera', [
        l(
          'Sensor',
          [p.tipoSensor, p.resolucaoFotoMp ? `${p.resolucaoFotoMp} MP` : null]
            .filter(Boolean)
            .join(' · '),
        ),
        l('Vídeo', p.resolucaoVideo),
        l('Estabilização', p.estabilizacao),
      ]),
      grupo('Bateria e navegação', [
        l(
          'Bateria',
          [p.tipoBateria, p.capacidadeBateriaMah ? `${p.capacidadeBateriaMah} mAh` : null]
            .filter(Boolean)
            .join(' · '),
        ),
        l('Carregamento', p.tempoCarregamentoMinutos, ' min'),
        l('Navegação', sim(p.gpsIntegrado, 'GPS')),
        l('Sensores', sim(p.sensoresAnticolisao, 'Anticolisão')),
      ]),
      grupo('Geral', [
        l('Tipo', p.tipoAcessorio),
        l('SKU', p.sku),
        l('Garantia', p.garantiaMeses, ' meses'),
      ]),
    ].filter((g) => g.linhas.length);
  });

  constructor() {
    if (this.auth.temPapel('CLIENTE')) this.carregarFavoritos();

    const rota = inject(ActivatedRoute);
    rota.paramMap
      .pipe(
        switchMap((params) => {
          const slug = params.get('slug') ?? '';
          this.naoEncontrado.set(false);
          this.fotoAtual.set(0);
          this.quantidade.set(1);
          this.loja
            .listarCompativeis(slug)
            .pipe(catchError(() => of([])))
            .subscribe((c) => this.compativeis.set(c));
          return this.loja.buscarProduto(slug).pipe(
            catchError((e: HttpErrorResponse) => {
              this.naoEncontrado.set(e.status === 404);
              if (e.status !== 404) this.avisos.mostrarErro(e, 'Não foi possível carregar o produto.');
              return of(null);
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((p) => {
        this.produto.set(p);
        if (!p) return;
        this.titulo.setTitle(`${p.metaTitle || p.nome} · Aeria`);
        if (p.metaDescription)
          this.meta.updateTag({ name: 'description', content: p.metaDescription });
      });
  }

  alternarFavorito(idProduto: number): void {
    if (!this.auth.autenticado()) {
      void this.router.navigate(['/entrar'], { queryParams: { volta: this.router.url } });
      return;
    }
    if (!this.auth.temPapel('CLIENTE')) {
      void this.router.navigate(['/acesso-negado']);
      return;
    }
    if (this.atualizandoFavoritos()) return;

    const favoritos = this.idsFavoritos();
    if (!favoritos) {
      this.carregarFavoritos();
      return;
    }

    const remover = favoritos.has(idProduto);
    this.erroFavoritos.set(null);
    this.atualizandoFavoritos.set(true);
    const requisicao = remover ? this.desejos.remover(idProduto) : this.desejos.adicionar(idProduto);
    requisicao
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.atualizandoFavoritos.set(false)),
      )
      .subscribe({
        next: () => {
          const atualizados = new Set(favoritos);
          if (remover) atualizados.delete(idProduto);
          else atualizados.add(idProduto);
          this.idsFavoritos.set(atualizados);
        },
        error: (e: HttpErrorResponse) => {
          this.avisos.mostrarErro(e,
            (remover ? 'Não foi possível remover dos favoritos.' : 'Não foi possível salvar nos favoritos.'),
            (mensagem) => this.erroFavoritos.set(mensagem),
          );
        },
      });
  }

  private carregarFavoritos(): void {
    this.erroFavoritos.set(null);
    this.atualizandoFavoritos.set(true);
    this.desejos
      .listar()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.atualizandoFavoritos.set(false)),
      )
      .subscribe({
        next: (itens) => this.idsFavoritos.set(new Set(itens.map((item) => item.produto.id))),
        error: (e) => this.avisos.mostrarErro(e, 'Não foi possível carregar os favoritos.'),
      });
  }

  cardCompativel(c: ProdutoLojaResumo): ProdutoLojaItem {
    return {
      id: c.id,
      nome: c.nome,
      slug: c.slug,
      tipo: { id: 2, nome: 'ACESSORIO' },
      marca: c.marca ? { nome: c.marca } : null,
      precoMinimo: c.precoMinimo,
      imagemPrincipal: c.imagemPrincipal ?? null,
      disponivel: true,
      resumo: c.resumo ?? null,
    };
  }

  /** Põe no carrinho (#24): sem token, cria o carrinho anônimo antes. */
  adicionarAoCarrinho(idProduto: number): void {
    if (this.adicionando()) return;
    this.adicionando.set(true);
    this.erroCarrinho.set(null);
    const quantidade = this.quantidade();
    const inicio: Observable<unknown> = this.carrinho.token() ? of(null) : this.carrinho.criar();
    inicio.pipe(switchMap(() => this.carrinho.adicionar(idProduto, quantidade))).subscribe({
      next: () => void this.router.navigate(['/carrinho']),
      error: (e: HttpErrorResponse) => {
        this.adicionando.set(false);
        this.avisos.mostrarErro(e, 'Não foi possível adicionar ao carrinho.',
          (mensagem) => this.erroCarrinho.set(mensagem));
      },
    });
  }

  mudarQuantidade(delta: number): void {
    const max = Math.max(this.produto()?.disponivel ?? 1, 1);
    this.quantidade.update((q) => Math.min(Math.max(q + delta, 1), max));
  }
}
