import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import {
  Carrinho,
  CotacaoFrete,
  ItemCarrinho,
  MODALIDADE_ENTREGA,
} from '../../../core/models/compra.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { AuthService } from '../../../core/services/auth.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { CheckoutService } from '../../../core/services/checkout.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { ListaDesejosService } from '../../../core/services/lista-desejos.service';
import { reais } from '../../../core/utils/moeda';
import { textoCondicoes } from '../../../core/utils/pagamento';
import { ProdutoLojaItem } from '../../../core/models/loja.model';
import { LojaService } from '../../../core/services/loja.service';
import { Pcard } from '../../catalogo/pcard/pcard';

/** Nomes das modalidades como no protótipo 02 (carrinho.html). */
const NOME_MODALIDADE: Record<number, string> = {
  [MODALIDADE_ENTREGA.EXPRESSA]: 'Expresso',
  [MODALIDADE_ENTREGA.PADRAO]: 'Padrão',
  [MODALIDADE_ENTREGA.RETIRADA_SHOWROOM]: 'Retirar no showroom',
};

/**
 * Carrinho (#24, protótipo 02 carrinho.html). Sem login vale o carrinho anônimo do token
 * (X-Carrinho-Token, RF16); logado, o carrinho do cliente (GET /conta/carrinho), que o
 * backend já juntou ao anônimo no login (RF17). O frete é uma prévia (#30) para o CEP do
 * endereço principal ou o digitado; a escolha vale de novo no checkout.
 */
@Component({
  selector: 'app-carrinho',
  imports: [RouterLink, Pcard],
  templateUrl: './carrinho.html',
  styleUrl: './carrinho.scss',
})
export class CarrinhoPagina implements OnInit {
  private readonly avisos = inject(AvisoService);
  private readonly carrinhos = inject(CarrinhoService);
  private readonly checkout = inject(CheckoutService);
  private readonly auth = inject(AuthService);
  private readonly enderecos = inject(EnderecoClienteService);
  private readonly desejos = inject(ListaDesejosService);

  protected readonly reais = reais;
  protected readonly condicoes = textoCondicoes;
  protected readonly nomeModalidade = NOME_MODALIDADE;

  readonly carrinho = signal<Carrinho | null>(null);

  /** Avisos do recálculo (#25) em texto para o cliente; código desconhecido sai genérico. */
  textoAviso(codigo: string): string {
    const textos: Record<string, string> = {
      CUPOM_REMOVIDO_VALOR_MINIMO: 'O cupom saiu: o carrinho ficou abaixo da compra mínima.',
      CUPOM_REMOVIDO_FORA_DA_VIGENCIA: 'O cupom saiu: ele não está mais valendo.',
      CUPOM_REMOVIDO_LIMITE_TOTAL_ATINGIDO: 'O cupom saiu: ele atingiu o limite de usos.',
      CUPOM_REMOVIDO_LIMITE_POR_CLIENTE_ATINGIDO: 'O cupom saiu: você já usou este cupom.',
      CUPOM_REMOVIDO_SEM_ITENS_ELEGIVEIS: 'O cupom saiu: nenhum item do carrinho vale para ele.',
      CUPOM_REMOVIDO_CUPOM_INEXISTENTE: 'O cupom saiu: ele foi desativado.',
      CUPOM_REMOVIDO_SOMENTE_PRIMEIRO_PEDIDO: 'O cupom saiu: ele vale só para o primeiro pedido.',
      CUPOM_REMOVIDO_NAO_ACUMULA_COM_PROMOCAO: 'O cupom saiu: ele não vale para itens já em promoção.',
    };
    return textos[codigo] ?? (codigo.startsWith('CUPOM_REMOVIDO') ? 'O cupom foi removido do carrinho.' : codigo);
  }
  readonly recomendados = signal<ProdutoLojaItem[]>([]);
  private readonly loja = inject(LojaService);
  private idsRecomendados = '';
  readonly carregando = signal(true);
  readonly cep = signal('');
  readonly cotacoes = signal<CotacaoFrete[]>([]);
  readonly modalidade = signal<number | null>(null);
  readonly cupom = signal('');
  readonly erro = signal<string | null>(null);

  readonly itens = computed(() => this.carrinho()?.itens ?? []);
  readonly quantidade = computed(() => this.itens().reduce((s, i) => s + i.quantidade, 0));
  readonly cotacao = computed(
    () => this.cotacoes().find((c) => c.modalidade.id === this.modalidade()) ?? null,
  );
  readonly total = computed(() => (this.carrinho()?.total ?? 0) + (this.cotacao()?.custo ?? 0));

  ngOnInit(): void {
    const logado = this.auth.temPapel('CLIENTE');
    const req = logado
      ? this.carrinhos.doCliente()
      : this.carrinhos.token()
        ? this.carrinhos.buscar()
        : null;
    if (!req) {
      this.carregando.set(false);
      return;
    }
    req.subscribe({
      next: (c) => {
        this.definir(c);
        this.carregando.set(false);
        if (logado) this.cepDoEndereco();
      },
      error: (e: HttpErrorResponse) => {
        // token de carrinho desconhecido: o próximo item cria outro
        if (e.status === 404) this.carrinhos.esquecer();
        else this.avisos.mostrarErro(e, 'Não foi possível carregar o carrinho.');
        this.carregando.set(false);
      },
    });
  }

  private definir(c: Carrinho): void {
    this.carrinho.set(c);
    // sugestões só mudam quando muda o conjunto de produtos
    const ids = (c.itens ?? []).map((i) => i.produto.id).sort((a, b) => a - b);
    if (ids.join(',') !== this.idsRecomendados) {
      this.idsRecomendados = ids.join(',');
      if (ids.length)
        this.loja.recomendacoes(ids, 4).subscribe({
          next: (r) => this.recomendados.set(r),
          error: () => this.recomendados.set([]),
        });
      else this.recomendados.set([]);
    }
    if (c.cupom) this.cupom.set(c.cupom.codigo);
    // itens mudaram: o frete cotado antes não vale mais
    if (this.cotacoes().length) this.cotar();
  }

  private cepDoEndereco(): void {
    this.enderecos.listar().subscribe({
      next: (lista) => {
        const e = lista.find((x) => x.principal) ?? lista[0];
        if (e) {
          this.cep.set(e.cep.replace(/\D/g, ''));
          this.cotar();
        }
      },
      error: () => undefined,
    });
  }

  alterarCep(valor: string): void {
    this.cep.set(valor.replace(/\D/g, '').slice(0, 8));
  }

  cotar(): void {
    if (this.cep().length !== 8 || !this.itens().length) return;
    this.erro.set(null);
    this.checkout.cotar(this.cep()).subscribe({
      next: (cot) => {
        this.cotacoes.set(cot);
        const atual = cot.find((c) => c.modalidade.id === this.modalidade());
        this.modalidade.set(atual?.modalidade.id ?? cot[0]?.modalidade.id ?? null);
      },
      error: (e: HttpErrorResponse) =>
        this.avisos.mostrarErro(e, 'Não foi possível cotar o frete.', (mensagem) => this.erro.set(mensagem)),
    });
  }

  cepFormatado(): string {
    const c = this.cep();
    return c.length > 5 ? `${c.slice(0, 5)}-${c.slice(5)}` : c;
  }

  nome(c: CotacaoFrete): string {
    return this.nomeModalidade[c.modalidade.id] ?? c.modalidade.nome;
  }

  prazo(c: CotacaoFrete): string {
    return `${c.prazoDias} ${c.prazoDias === 1 ? 'dia útil' : 'dias úteis'}`;
  }

  mudarQuantidade(i: ItemCarrinho, delta: number): void {
    const nova = i.quantidade + delta;
    if (nova < 1) return;
    this.executar(this.carrinhos.alterar(i.id, nova));
  }

  remover(i: ItemCarrinho): void {
    this.executar(this.carrinhos.remover(i.id));
  }

  salvarNosFavoritos(i: ItemCarrinho): void {
    if (!this.auth.temPapel('CLIENTE')) {
      this.avisos.mostrar('Entre na sua conta para salvar nos favoritos.', 'erro');
      return;
    }
    this.desejos.adicionar(i.produto.id).subscribe({
      next: () => this.remover(i),
      error: (e: HttpErrorResponse) => this.avisos.mostrarErro(e, 'Não foi possível salvar.', (mensagem) => this.erro.set(mensagem)),
    });
  }

  aplicarCupom(): void {
    const codigo = this.cupom().trim();
    if (codigo) this.executar(this.carrinhos.aplicarCupom(codigo));
  }

  removerCupom(): void {
    this.cupom.set('');
    this.executar(this.carrinhos.removerCupom());
  }

  private executar(req: Observable<Carrinho>): void {
    this.erro.set(null);
    req.subscribe({
      next: (c) => this.definir(c),
      error: (e: HttpErrorResponse) =>
        this.avisos.mostrarErro(e, 'Não foi possível atualizar o carrinho.', (mensagem) => this.erro.set(mensagem)),
    });
  }
}
