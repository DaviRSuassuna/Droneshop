import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { EnderecoCliente } from '../../../core/models/cliente.model';
import {
  Carrinho,
  CotacaoFrete,
  METODO_PAGAMENTO,
  MODALIDADE_ENTREGA,
} from '../../../core/models/compra.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { CheckoutService } from '../../../core/services/checkout.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { reais } from '../../../core/utils/moeda';
import {
  descontoPix,
  maxParcelas,
  opcoesParcelas,
  reaisInteiro,
  valorNoPix,
} from '../../../core/utils/pagamento';
import { CepPipe } from '../../../shared/pipes/cep.pipe';

/** Nomes das modalidades como no protótipo 02 (checkout.html). */
const NOME_MODALIDADE: Record<number, string> = {
  [MODALIDADE_ENTREGA.EXPRESSA]: 'Expresso',
  [MODALIDADE_ENTREGA.PADRAO]: 'Padrão',
  [MODALIDADE_ENTREGA.RETIRADA_SHOWROOM]: 'Retirar no showroom',
};

/**
 * Checkout (#26, protótipo 02 checkout.html): ao entrar reserva o estoque (#23), cota o frete
 * do endereço escolhido (#30) e cria o pedido antes de abrir o Checkout Pro.
 */
@Component({
  selector: 'app-checkout',
  imports: [RouterLink, CepPipe],
  templateUrl: './checkout.html',
  styleUrl: './checkout.scss',
})
export class Checkout implements OnInit {
  private readonly carrinhos = inject(CarrinhoService);
  private readonly checkout = inject(CheckoutService);
  private readonly enderecosService = inject(EnderecoClienteService);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly router = inject(Router);

  protected readonly reais = reais;
  protected readonly METODO = METODO_PAGAMENTO;
  protected readonly nomeModalidade = NOME_MODALIDADE;

  readonly carrinho = signal<Carrinho | null>(null);
  readonly enderecos = signal<EnderecoCliente[]>([]);
  readonly cotacoes = signal<CotacaoFrete[]>([]);
  readonly idEndereco = signal<number | null>(null);
  readonly modalidade = signal<number | null>(null);
  readonly metodo = signal<number>(METODO_PAGAMENTO.CARTAO);
  /** null = o máximo sem juros, primeira opção do protótipo. */
  readonly parcelas = signal<number | null>(null);
  readonly erro = signal<string | null>(null);
  readonly enviando = signal(false);
  readonly pedidoCriado = signal(false);
  readonly rotuloPagamento = computed(() =>
    this.metodo() === METODO_PAGAMENTO.FATURAMENTO_PJ ? 'Confirmar pedido' : 'Pagar com Mercado Pago',
  );

  readonly cotacao = computed(
    () => this.cotacoes().find((c) => c.modalidade.id === this.modalidade()) ?? null,
  );
  readonly frete = computed(() => this.cotacao()?.custo ?? 0);
  /** Total sem o desconto Pix (é o que vai para cartão e boleto). */
  readonly bruto = computed(() => (this.carrinho()?.total ?? 0) + this.frete());
  readonly pix = computed(() => this.metodo() === METODO_PAGAMENTO.PIX);
  readonly descontoPix = computed(() => (this.pix() ? descontoPix(this.bruto()) : 0));
  readonly total = computed(() => (this.pix() ? valorNoPix(this.bruto()) : this.bruto()));
  readonly maxParcelas = computed(() => maxParcelas(this.bruto()));
  readonly totalNoPix = computed(() => valorNoPix(this.bruto()));
  /** "12× de R$ 1.265 sem juros", "6× de R$ 2.530 sem juros", "À vista · R$ 15.181". */
  readonly opcoesParcelas = computed(() =>
    opcoesParcelas(this.bruto()).map((n) => ({
      n,
      rotulo:
        n === 1
          ? `À vista · ${reaisInteiro(this.bruto())}`
          : `${n}× de ${reaisInteiro(this.bruto() / n)} sem juros`,
    })),
  );

  ngOnInit(): void {
    this.carrinhos.reservar().subscribe({
      next: (c) => this.carrinho.set(c),
      error: (e: HttpErrorResponse) =>
        this.erro.set(this.texto(e, 'Não foi possível reservar os itens.')),
    });
    this.enderecosService.listar().subscribe((lista) => {
      this.enderecos.set(lista);
      const principal = lista.find((e) => e.principal) ?? lista[0];
      if (principal) this.escolherEndereco(principal);
    });
  }

  escolherEndereco(e: EnderecoCliente): void {
    this.idEndereco.set(e.id);
    this.checkout.cotar(e.cep).subscribe((cot) => {
      this.cotacoes.set(cot);
      const padrao = cot.find((c) => c.modalidade.id === MODALIDADE_ENTREGA.PADRAO) ?? cot[0];
      this.modalidade.set(padrao?.modalidade.id ?? null);
    });
  }

  prazo(c: CotacaoFrete): string {
    if (c.modalidade.id === MODALIDADE_ENTREGA.RETIRADA_SHOWROOM)
      return 'Palmas, Plano Diretor Sul · disponível amanhã';
    return `Receba em ${c.prazoDias} ${c.prazoDias === 1 ? 'dia útil' : 'dias úteis'}`;
  }

  linhaEndereco(e: EnderecoCliente): string {
    const comp = e.complemento ? `, ${e.complemento}` : '';
    return `${e.logradouro}, ${e.numero}${comp}`;
  }

  confirmar(): void {
    if (this.enviando() || this.pedidoCriado()) return;
    const idEndereco = this.idEndereco();
    const cot = this.cotacao();
    if (!idEndereco || !cot) {
      this.erro.set('Escolha o endereço e a entrega.');
      return;
    }
    const metodo = this.metodo();
    const parcelas = metodo === METODO_PAGAMENTO.CARTAO ? Math.min(this.parcelas() ?? this.maxParcelas(), this.maxParcelas()) : null;
    this.enviando.set(true);
    this.erro.set(null);
    this.checkout
      .confirmar({
        idEndereco,
        idModalidadeEntrega: cot.modalidade.id,
        codigoServicoTransportadora: cot.codigoServicoTransportadora,
        idMetodoPagamento: metodo,
        parcelas,
      })
      .subscribe({
        next: (pedido) => {
          this.pedidoCriado.set(true);
          this.carrinhos.esquecer();
          const erroPagamento = (e: HttpErrorResponse) => {
            this.enviando.set(false);
            this.erro.set(this.texto(e, 'Não foi possível iniciar o pagamento.'));
          };
          if (metodo === METODO_PAGAMENTO.FATURAMENTO_PJ) {
            this.pedidos.pagar(pedido.id, { idMetodo: metodo }).subscribe({
              next: () => void this.router.navigate(['/pedido-confirmado', pedido.id]),
              error: erroPagamento,
            });
          } else {
            this.pedidos.iniciarCheckoutPro(pedido.id).subscribe({
              next: ({ urlPagamento }) => window.location.assign(urlPagamento),
              error: erroPagamento,
            });
          }
        },
        error: (e: HttpErrorResponse) => {
          this.enviando.set(false);
          this.erro.set(this.texto(e, 'Não foi possível confirmar o pedido.'));
        },
      });
  }

  private texto(e: HttpErrorResponse, padrao: string): string {
    const p = e.error as ProblemDetail | null;
    return p?.errors?.[0]?.message ?? p?.detail ?? padrao;
  }
}
