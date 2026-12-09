import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, map, of, startWith, switchMap } from 'rxjs';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { Pedido, STATUS_PEDIDO } from '../../../core/models/pedido.model';
import { AuthService } from '../../../core/services/auth.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { reais } from '../../../core/utils/moeda';
import { FormularioPagamento } from '../formulario-pagamento/formulario-pagamento';

const METODOS_DISPONIVEIS: Partial<Record<number, string>> = {
  [METODO_PAGAMENTO.PIX]: 'Pix',
  [METODO_PAGAMENTO.CARTAO]: 'Cartão de crédito',
  [METODO_PAGAMENTO.BOLETO]: 'Boleto',
};

type EstadoPagamento =
  | { tipo: 'disponivel'; pedido: Pedido; idMetodo: number; nomeMetodo: string; email: string }
  | { tipo: 'indisponivel'; mensagem: string };

@Component({
  selector: 'app-pagamento-pedido',
  imports: [RouterLink, FormularioPagamento],
  template: `
    <main>
      <div class="wrap pagehead"><h1>Pagar pedido</h1></div>
      @if (estado(); as dados) {
        @if (dados.tipo === 'disponivel') {
          <div class="wrap two pagamento">
            <aside class="panel" aria-labelledby="titulo-resumo">
              <div class="ph2"><h2 id="titulo-resumo">Pedido #{{ dados.pedido.numero }}</h2></div>
              <div class="sum">
                <div><span>Método</span><span>{{ dados.nomeMetodo }}</span></div>
                <div class="tot">
                  <span>Total</span><b class="num">{{ reais(dados.pedido.valorTotal) }}</b>
                </div>
              </div>
            </aside>
            <section class="panel" aria-labelledby="titulo-pagamento">
              <div class="ph2"><h2 id="titulo-pagamento">Pagamento</h2></div>
              <app-formulario-pagamento
                #formulario
                [idPedido]="dados.pedido.id"
                [total]="dados.pedido.valorTotal"
                [metodo]="dados.idMetodo"
                [parcelas]="dados.pedido.parcelas ?? 1"
                (aprovado)="irParaConfirmacao($event)"
              />
              @if (!formulario.aguardando()) {
                <button class="btn p block pagar" type="button"
                  [disabled]="formulario.ocupado()" (click)="pagar(formulario, dados)">
                  {{ formulario.enviando() ? 'Processando…' : 'Pagar ' + reais(dados.pedido.valorTotal) }}
                </button>
              }
            </section>
          </div>
        } @else {
          <div class="wrap">
            <div class="panel">
              <p role="status">{{ dados.mensagem }}</p>
              <a class="btn" routerLink="/conta/pedidos">Meus pedidos</a>
            </div>
          </div>
        }
      } @else {
        <div class="wrap"><p role="status">Carregando pedido…</p></div>
      }
    </main>
  `,
  styles: `
    @media (min-width: 801px) {
      .two.pagamento {
        grid-template-columns: minmax(0, 380px) minmax(0, 1fr);
      }
    }
    .pagar {
      margin-top: 18px;
    }
    .pagamento > aside {
      min-width: 0;
      overflow-wrap: anywhere;
    }
  `,
})
export class PagamentoPedido {
  private readonly rota = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly auth = inject(AuthService);

  protected readonly reais = reais;
  protected readonly estado = toSignal(this.rota.paramMap.pipe(
    switchMap((params) => {
      const id = Number(params.get('id'));
      if (!Number.isSafeInteger(id) || id <= 0) {
        return of(this.indisponivel('Pedido indisponível.'));
      }
      return this.pedidos.buscar(id).pipe(
        switchMap((pedido) => this.prepararPagamento(pedido)),
        catchError(() => of(this.indisponivel('Não foi possível carregar o pagamento do pedido.'))),
        startWith(null),
      );
    }),
  ));

  protected pagar(formulario: FormularioPagamento, dados: Extract<EstadoPagamento, { tipo: 'disponivel' }>): void {
    void formulario.pagar(() => of({ id: dados.pedido.id, email: dados.email }));
  }

  protected irParaConfirmacao(id: number): void {
    void this.router.navigate(['/pedido-confirmado', id]);
  }

  private prepararPagamento(pedido: Pedido) {
    if (pedido.status.id !== STATUS_PEDIDO.PENDENTE) {
      return of(this.indisponivel('Este pedido não está aguardando pagamento.'));
    }
    const idMetodo = pedido.metodoPagamento?.id;
    if (idMetodo === METODO_PAGAMENTO.FATURAMENTO_PJ) {
      return of(this.indisponivel('Este pedido é de faturamento PJ.'));
    }
    const nomeMetodo = idMetodo === undefined ? undefined : METODOS_DISPONIVEIS[idMetodo];
    if (idMetodo === undefined || !nomeMetodo) {
      return of(this.indisponivel('O método de pagamento deste pedido está indisponível.'));
    }
    return this.auth.eu().pipe(
      map(({ email }): EstadoPagamento => ({ tipo: 'disponivel', pedido, idMetodo, nomeMetodo, email })),
    );
  }

  private indisponivel(mensagem: string): EstadoPagamento {
    return { tipo: 'indisponivel', mensagem };
  }
}
