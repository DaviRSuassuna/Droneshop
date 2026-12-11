import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { EMPTY, catchError, map, of, tap } from 'rxjs';
import { EnderecoCliente } from '../../../core/models/cliente.model';
import {
  Carrinho,
  CotacaoFrete,
  METODO_PAGAMENTO,
  MODALIDADE_ENTREGA,
} from '../../../core/models/compra.model';
import { Pedido } from '../../../core/models/pedido.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { CheckoutService } from '../../../core/services/checkout.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { reais } from '../../../core/utils/moeda';
import { descontoPix, maxParcelas, valorNoPix } from '../../../core/utils/pagamento';
import { CepPipe } from '../../../shared/pipes/cep.pipe';
import { FormularioPagamento } from '../formulario-pagamento/formulario-pagamento';

/** Nomes das modalidades como no protótipo 02 (checkout.html). */
const NOME_MODALIDADE: Record<number, string> = {
  [MODALIDADE_ENTREGA.EXPRESSA]: 'Expresso',
  [MODALIDADE_ENTREGA.PADRAO]: 'Padrão',
  [MODALIDADE_ENTREGA.RETIRADA_SHOWROOM]: 'Retirar no showroom',
};

@Component({
  selector: 'app-checkout',
  imports: [RouterLink, CepPipe, FormularioPagamento],
  templateUrl: './checkout.html',
  styleUrl: './checkout.scss',
})
export class Checkout implements OnInit {
  private readonly avisos = inject(AvisoService);
  private readonly carrinhos = inject(CarrinhoService);
  private readonly checkout = inject(CheckoutService);
  private readonly enderecosService = inject(EnderecoClienteService);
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
  protected readonly pedidoCriado = signal<Pedido | null>(null);
  protected readonly enderecoSelecionado = computed(() =>
    this.enderecos().find((endereco) => endereco.id === this.idEndereco()) ?? null,
  );
  readonly cotacao = computed(
    () => this.cotacoes().find((c) => c.modalidade.id === this.modalidade()) ?? null,
  );
  readonly frete = computed(() => this.cotacao()?.custo ?? 0);
  /** Total sem o desconto Pix. */
  readonly bruto = computed(() => (this.carrinho()?.total ?? 0) + this.frete());
  readonly pix = computed(() => this.metodo() === METODO_PAGAMENTO.PIX);
  readonly descontoPix = computed(() => (this.pix() ? descontoPix(this.bruto()) : 0));
  readonly total = computed(() =>
    this.pedidoCriado()?.valorTotal ?? (this.pix() ? valorNoPix(this.bruto()) : this.bruto()),
  );
  readonly maxParcelas = computed(() => maxParcelas(this.bruto()));
  readonly parcelasSelecionadas = computed(() =>
    this.pedidoCriado()?.parcelas ??
    Math.min(this.parcelas() ?? this.maxParcelas(), this.maxParcelas()),
  );

  ngOnInit(): void {
    this.carrinhos.reservar().subscribe({
      next: (c) => this.carrinho.set(c),
      error: (e: HttpErrorResponse) =>
        this.avisos.mostrarErro(e, 'Não foi possível reservar os itens.', (mensagem) => this.erro.set(mensagem)),
    });
    this.enderecosService.listar().subscribe({
      next: (lista) => {
        this.enderecos.set(lista);
        const principal = lista.find((e) => e.principal) ?? lista[0];
        if (principal) this.escolherEndereco(principal);
      },
      error: (e) => this.avisos.mostrarErro(e, 'Não foi possível carregar os endereços.'),
    });
  }

  escolherEndereco(e: EnderecoCliente): void {
    this.idEndereco.set(e.id);
    this.checkout.cotar(e.cep).subscribe({
      next: (cot) => {
        this.cotacoes.set(cot);
        const padrao = cot.find((c) => c.modalidade.id === MODALIDADE_ENTREGA.PADRAO) ?? cot[0];
        this.modalidade.set(padrao?.modalidade.id ?? null);
      },
      error: (erro) => this.avisos.mostrarErro(erro, 'Não foi possível cotar o frete.',
        (mensagem) => this.erro.set(mensagem)),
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

  protected pagar(formulario: FormularioPagamento): void {
    if (formulario.ocupado()) return;
    this.erro.set(null);
    const criado = this.pedidoCriado();
    if (criado) {
      void formulario.pagar(() => of(criado.id));
      return;
    }

    const idEndereco = this.idEndereco();
    const cotacao = this.cotacao();
    if (!idEndereco || !cotacao) {
      this.erro.set('Escolha o endereço e a entrega.');
      return;
    }
    const metodo = this.metodo();
    void formulario.pagar((parcelas) => this.criarPedido(idEndereco, cotacao, metodo, parcelas));
  }

  private criarPedido(idEndereco: number, cotacao: CotacaoFrete, metodo: number, parcelas: number | null) {
    return this.checkout.confirmar({
      idEndereco,
      idModalidadeEntrega: cotacao.modalidade.id,
      codigoServicoTransportadora: cotacao.codigoServicoTransportadora,
      idMetodoPagamento: metodo,
      parcelas,
    }).pipe(
      tap((pedido) => {
        this.pedidoCriado.set(pedido);
        this.carrinhos.esquecer();
      }),
      map((pedido) => pedido.id),
      catchError((e: HttpErrorResponse) => {
        this.avisos.mostrarErro(e, 'Não foi possível confirmar o pedido.', (mensagem) => this.erro.set(mensagem));
        return EMPTY;
      }),
    );
  }

  protected irParaConfirmacao(idPedido: number): void {
    void this.router.navigate(['/pedido-confirmado', idPedido]);
  }
}
