import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CupomLoja, OfertaLoja, ProdutoLojaItem } from '../../../core/models/loja.model';
import { LojaService } from '../../../core/services/loja.service';
import {
  DroneHelices,
  modeloHelices,
} from '../../../shared/components/drone-helices/drone-helices';
import { BlurRevealDirective } from '../../../shared/directives/blur-reveal.directive';
import { ContarDirective } from '../../../shared/directives/contar.directive';
import { Pcard } from '../pcard/pcard';
import { PrecoPipe } from '../preco.pipe';
import { textoCondicoes } from '../../../core/utils/pagamento';

const DIA = 86_400_000;

/**
 * Ofertas (protótipo 02: ofertas.html): promoções vigentes de produto e kits marcados para
 * Ofertas (/loja/ofertas). A oferta em destaque é a de maior desconto entre os drones com
 * hélices animadas (como o Nimbus do protótipo); sem nenhum, a de maior desconto. O contador vai
 * até o fim da promoção que acaba primeiro.
 */
@Component({
  selector: 'app-ofertas',
  imports: [RouterLink, Pcard, PrecoPipe, BlurRevealDirective, DroneHelices, ContarDirective],
  templateUrl: './ofertas.html',
  styleUrl: './ofertas.scss',
})
export class Ofertas {
  /** "12× R$ 357 sem juros · R$ 4.075 no Pix" abaixo do preço da oferta relâmpago. */
  readonly condicoes = textoCondicoes;

  /** Barra da oferta relâmpago: vendidas ÷ (vendidas + estoque), como "72% vendido". */
  vendido(o: OfertaLoja): { pct: number; resta: number } | null {
    if (o.vendidas == null || o.disponivel == null) return null;
    const total = o.vendidas + o.disponivel;
    return total ? { pct: Math.round((o.vendidas / total) * 100), resta: o.disponivel } : null;
  }

  readonly ofertas = signal<OfertaLoja[]>([]);
  private readonly agora = Date.now();

  readonly desconto = (o: OfertaLoja) =>
    o.precoDe > 0 ? Math.round((1 - o.precoPor / o.precoDe) * 100) : 0;

  readonly destaque = computed(() => {
    const porDesconto = [...this.ofertas()].sort((a, b) => this.desconto(b) - this.desconto(a));
    return porDesconto.find((o) => this.helices(o)) ?? porDesconto[0] ?? null;
  });
  readonly helices = (o: OfertaLoja) => modeloHelices(o.produto.slug);
  readonly descontoMaximo = computed(() => Math.max(0, ...this.ofertas().map(this.desconto)));
  readonly fim = computed(() => {
    const datas = this.ofertas()
      .map((o) => o.promocao?.dataFim)
      .filter((d): d is string => !!d)
      .map((d) => new Date(d).getTime());
    return datas.length ? Math.min(...datas) : null;
  });
  /** Dias até o fim da campanha, para a faixa de números (conta a partir de zero). */
  readonly diasRestantes = computed(() => (this.fim() ? Number(this.restante().dias) : null));
  readonly restante = computed(() => {
    const fim = this.fim();
    const ms = fim ? Math.max(fim - this.agora, 0) : 0;
    const dois = (n: number) => `${n}`.padStart(2, '0');
    return {
      dias: dois(Math.floor(ms / DIA)),
      horas: dois(Math.floor((ms % DIA) / 3_600_000)),
      min: dois(Math.floor((ms % 3_600_000) / 60_000)),
    };
  });

  private readonly loja = inject(LojaService);
  readonly cupons = signal<CupomLoja[]>([]);

  constructor() {
    this.loja
      .listarOfertas()
      .subscribe((o) => this.ofertas.set(o));
    this.loja.listarCuponsDasOfertas().subscribe((c) => this.cupons.set(c));
  }

  textoCupom(c: CupomLoja): string {
    const valor = c.tipoDesconto === 'PERCENTUAL' ? `${c.valor}% off` : `R$ ${c.valor} off`;
    const min = c.valorMinimo ? ` acima de R$ ${c.valorMinimo}` : '';
    return `${valor}${min}${c.primeiroPedido ? ' no primeiro pedido' : ''}`;
  }

  card(o: OfertaLoja): ProdutoLojaItem {
    return {
      id: o.produto.id,
      nome: o.produto.nome,
      slug: o.produto.slug,
      tipo: { id: 0, nome: '' },
      marca: o.produto.marca ? { nome: o.produto.marca } : null,
      precoMinimo: o.precoPor,
      imagemPrincipal: o.produto.imagemPrincipal ?? null,
      disponivel: true,
      resumo: o.produto.resumo ?? null,
    };
  }
}
