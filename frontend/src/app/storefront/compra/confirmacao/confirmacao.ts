import { DatePipe } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { Pedido } from '../../../core/models/pedido.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { reais } from '../../../core/utils/moeda';
import { CepPipe } from '../../../shared/pipes/cep.pipe';

@Component({
  selector: 'app-confirmacao',
  imports: [RouterLink, DatePipe, CepPipe],
  templateUrl: './confirmacao.html',
  styleUrl: './confirmacao.scss',
})
export class Confirmacao implements OnInit {
  private readonly avisos = inject(AvisoService);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly rota = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);
  readonly pedido = signal<Pedido | null>(null);
  private readonly pagamento = computed(() => this.pedido()?.pagamentos.find((p) => p.vigente));
  protected readonly reais = reais;

  readonly faturamento = computed(
    () => this.pagamento()?.metodo.id === METODO_PAGAMENTO.FATURAMENTO_PJ,
  );
  readonly statusPagamento = computed(() => this.pagamento()?.status.nome);
  readonly pago = computed(() => this.statusPagamento() === 'APROVADO');
  readonly tituloPagamento = computed(() => {
    switch (this.statusPagamento()) {
      case 'APROVADO':
        return 'Pagamento aprovado';
      case 'PENDENTE':
        if (this.faturamento()) return 'Faturamento em análise';
        if (this.pagamento()?.metodo.id === METODO_PAGAMENTO.PIX) return 'Aguardando pagamento via Pix';
        if (this.pagamento()?.metodo.id === METODO_PAGAMENTO.BOLETO) return 'Aguardando pagamento do boleto';
        return 'Pagamento pendente';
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
    this.pedidos.buscar(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (pedido) => this.pedido.set(pedido),
      error: (e) => this.avisos.mostrarErro(e, 'Não foi possível carregar o pedido.'),
    });
  }

  metodo(): string {
    const m = (this.pagamento()?.metodo ?? this.pedido()?.metodoPagamento)?.nome;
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
