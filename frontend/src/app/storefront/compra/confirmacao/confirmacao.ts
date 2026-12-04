import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PagamentoPedido, Pedido } from '../../../core/models/pedido.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { reais } from '../../../core/utils/moeda';
import { CepPipe } from '../../../shared/pipes/cep.pipe';

/** Pedido confirmado (#26, protótipo 02 confirmacao.html). O id vem da rota. */
@Component({
  selector: 'app-confirmacao',
  imports: [RouterLink, DatePipe, CepPipe],
  templateUrl: './confirmacao.html',
  styleUrl: './confirmacao.scss',
})
export class Confirmacao implements OnInit {
  private readonly pedidos = inject(ContaPedidoService);

  private readonly rota = inject(ActivatedRoute);
  readonly pedido = signal<Pedido | null>(null);
  readonly pedidoIndisponivel = signal(false);
  readonly sincronizando = signal(false);
  readonly erroSincronizacao = signal(false);
  private readonly pagamento = signal<PagamentoPedido | null>(null);
  protected readonly reais = reais;

  readonly faturamento = computed(
    () => this.pedido()?.metodoPagamento?.id === METODO_PAGAMENTO.FATURAMENTO_PJ,
  );
  readonly statusPagamento = computed(() => this.pagamento()?.status.nome);
  readonly pago = computed(() => this.statusPagamento() === 'APROVADO');
  readonly tituloPagamento = computed(() => {
    if (this.sincronizando()) return 'Consultando pagamento…';
    if (this.erroSincronizacao()) return 'Não foi possível confirmar o pagamento';
    switch (this.statusPagamento()) {
      case 'APROVADO':
        return 'Pagamento aprovado';
      case 'PENDENTE':
        return this.faturamento() ? 'Faturamento em análise' : 'Pagamento pendente';
      case 'RECUSADO':
        return 'Pagamento não aprovado';
      case 'ESTORNADO':
        return 'Pagamento estornado';
      case 'ESTORNADO_PARCIAL':
        return 'Pagamento parcialmente estornado';
      default:
        return 'Pagamento não concluído';
    }
  });
  readonly unidades = computed(
    () => this.pedido()?.itens.reduce((s, i) => s + i.quantidade, 0) ?? 0,
  );

  ngOnInit(): void {
    const id = Number(this.rota.snapshot.paramMap.get('id'));
    const idPagamento = this.rota.snapshot.queryParamMap.get('payment_id')?.trim();
    const temPagamento = !!idPagamento && idPagamento !== 'null';
    this.sincronizando.set(temPagamento);
    this.pedidos.buscar(id).subscribe({
      next: (pedido) => {
        this.pedido.set(pedido);
        if (temPagamento) {
          this.pedidos.sincronizarPagamento(id, idPagamento).subscribe({
            next: (pagamento) => {
              this.pagamento.set(pagamento);
              this.sincronizando.set(false);
            },
            error: () => {
              this.erroSincronizacao.set(true);
              this.sincronizando.set(false);
            },
          });
        } else if (this.faturamento()) {
          this.pagamento.set(pedido.pagamentos.find((p) => p.vigente) ?? null);
        }
      },
      error: () => this.pedidoIndisponivel.set(true),
    });
  }

  metodo(): string {
    const m = this.pedido()?.metodoPagamento?.nome;
    return m === 'PIX'
      ? 'Pix'
      : m === 'BOLETO'
        ? 'Boleto'
        : m === 'CARTAO'
          ? 'Cartão de crédito'
          : (m ?? '');
  }

  /** "Pix · à vista", "Cartão de crédito · 12× sem juros", como no resumo do protótipo. */
  formaPagamento(): string {
    const n = this.pedido()?.parcelas ?? 1;
    return `${this.metodo()} · ${n > 1 ? `${n}× sem juros` : 'à vista'}`;
  }
}
