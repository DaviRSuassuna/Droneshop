import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  afterNextRender,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, exhaustMap, firstValueFrom, takeWhile, timer } from 'rxjs';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PagamentoBrickRequest } from '../../../core/models/pagamento-brick.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { MercadoPagoSdkService } from '../../../core/services/mercado-pago-sdk.service';

interface DadosBrick {
  token?: string;
  payment_method_id: string;
  issuer_id?: string | number;
  installments?: number;
  payer?: Partial<PagamentoBrickRequest['payer']>;
}

type ControleBrick = { unmount(): void };

const MOTIVOS_RECUSA = new Map([
  ['cc_rejected_bad_filled_card_number', 'Confira o número do cartão.'],
  ['cc_rejected_bad_filled_date', 'Confira a data de validade do cartão.'],
  ['cc_rejected_bad_filled_security_code', 'Confira o código de segurança do cartão.'],
  ['cc_rejected_bad_filled_other', 'Confira os dados do cartão.'],
  ['cc_rejected_insufficient_amount', 'O cartão está sem limite suficiente.'],
  ['cc_rejected_call_for_authorize', 'Peça ao emissor do cartão para autorizar o pagamento.'],
  ['cc_rejected_card_disabled', 'O cartão está desativado.'],
  ['cc_rejected_invalid_installments', 'O cartão não aceita esse parcelamento.'],
]);

@Component({
  selector: 'app-pagamento-brick',
  template: `
    <section aria-labelledby="titulo-pagamento-brick">
      <div class="ph2">
        <h2 id="titulo-pagamento-brick" tabindex="-1" #titulo>Pagamento</h2>
      </div>
      @if (carregando()) {
        <p role="status">Carregando pagamento…</p>
      }
      @if (erro(); as mensagem) {
        <p class="login-error" role="alert">{{ mensagem }}</p>
      }
      @if (aguardando()) {
        <p role="status">Aguardando confirmação do pagamento.</p>
      }
      <div [id]="'pagamento-brick-' + idPedido()" [hidden]="aguardando() || !!idPagamento()"></div>
      <div [id]="'status-pagamento-brick-' + idPedido()"></div>
    </section>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
  `,
})
export class PagamentoBrick implements OnDestroy {
  readonly idPedido = input.required<number>();
  readonly total = input.required<number>();
  readonly metodo = input.required<number>();
  readonly parcelas = input.required<number>();
  readonly email = input.required<string>();
  readonly aprovado = output<void>();
  readonly pendente = output<void>();

  private readonly sdk = inject(MercadoPagoSdkService);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly titulo = viewChild.required<ElementRef<HTMLElement>>('titulo');
  private pagamentoBrick?: ControleBrick;
  private statusBrick?: ControleBrick;
  private enviando = false;
  private aprovadoEmitido = false;

  protected readonly idPagamento = signal<string | null>(null);
  protected readonly aguardando = signal(false);
  protected readonly carregando = signal(true);
  protected readonly erro = signal<string | null>(null);

  constructor() {
    afterNextRender(() => {
      this.titulo().nativeElement.focus();
      void this.montarPagamento();
    });
  }

  ngOnDestroy(): void {
    this.pagamentoBrick?.unmount();
    this.statusBrick?.unmount();
  }

  private visual() {
    // O SDK também aplica as cores aos campos seguros, que ficam em iframes.
    const estilos = getComputedStyle(this.elemento.nativeElement);
    const cor = (token: string) => estilos.getPropertyValue(token).trim();
    return {
      style: {
        theme: 'dark',
        customVariables: {
          formBackgroundColor: cor('--bg2'),
          inputBackgroundColor: cor('--field'),
          textPrimaryColor: cor('--ink'),
          textSecondaryColor: cor('--ink2'),
          baseColor: cor('--ink'),
          buttonTextColor: cor('--bg'),
          outlinePrimaryColor: cor('--amber'),
          errorColor: cor('--warn'),
          successColor: cor('--ok'),
        },
      },
    };
  }

  private metodos() {
    switch (this.metodo()) {
      case METODO_PAGAMENTO.CARTAO:
        return { creditCard: 'all', maxInstallments: this.parcelas() };
      case METODO_PAGAMENTO.PIX:
        return { bankTransfer: ['pix'] };
      case METODO_PAGAMENTO.BOLETO:
        return { ticket: 'all' };
      default:
        throw new Error('Método de pagamento indisponível no Brick.');
    }
  }

  private async montarPagamento(): Promise<void> {
    const falha = () => this.falhaBrick('Não foi possível carregar o formulário de pagamento.');
    try {
      const sdk = await this.sdk.carregar();
      if (this.destroyRef.destroyed) return;
      const brick = await sdk.bricks().create('payment', `pagamento-brick-${this.idPedido()}`, {
        initialization: { amount: this.total(), payer: { email: this.email() } },
        customization: { paymentMethods: this.metodos(), visual: this.visual() },
        callbacks: {
          onReady: () => this.carregando.set(false),
          onError: falha,
          onSubmit: ({ formData }: { formData: DadosBrick }) => this.enviar(formData),
        },
      });
      if (this.destroyRef.destroyed) brick.unmount();
      else this.pagamentoBrick = brick;
    } catch {
      falha();
    }
  }

  private async enviar(dados: DadosBrick): Promise<void> {
    if (
      this.enviando || this.aguardando() || this.idPagamento() ||
      this.aprovadoEmitido || this.destroyRef.destroyed
    ) return;
    this.enviando = true;
    this.erro.set(null);
    try {
      const resultado = await firstValueFrom(
        this.pedidos.pagarComBrick(this.idPedido(), {
          token: dados.token,
          paymentMethodId: dados.payment_method_id,
          issuerId: dados.issuer_id?.toString(),
          installments: dados.installments,
          payer: {
            email: dados.payer?.email || this.email(),
            identification: dados.payer?.identification,
          },
        }).pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (!resultado || this.destroyRef.destroyed) return;

      switch (resultado.status.nome) {
        case 'APROVADO':
          this.emitirAprovacao();
          break;
        case 'PENDENTE':
          this.aguardando.set(true);
          // Cartão em análise antifraude também fica pendente: acompanha sem a tela do Pix/boleto.
          if (this.metodo() !== METODO_PAGAMENTO.CARTAO) {
            this.idPagamento.set(resultado.idPagamentoGateway);
            void this.montarStatus(resultado.idPagamentoGateway);
          }
          this.acompanhar(resultado.idPagamentoGateway);
          this.pendente.emit();
          break;
        default:
          this.erro.set(MOTIVOS_RECUSA.get(resultado.detalheStatus ?? '') ??
            'Pagamento não aprovado. Confira os dados e tente novamente.');
      }
    } catch (erro: unknown) {
      if (this.destroyRef.destroyed) return;
      const problema = erro instanceof HttpErrorResponse ? (erro.error as ProblemDetail | null) : null;
      this.erro.set(problema?.errors?.[0]?.message ?? problema?.detail ??
        'Não foi possível concluir o pagamento. Tente novamente.');
      throw erro;
    } finally {
      this.enviando = false;
    }
  }

  private async montarStatus(paymentId: string): Promise<void> {
    const falha = () => this.falhaBrick('Não foi possível exibir os dados do pagamento.');
    this.carregando.set(true);
    try {
      const sdk = await this.sdk.carregar();
      if (this.destroyRef.destroyed) return;
      const brick = await sdk.bricks().create('statusScreen', `status-pagamento-brick-${this.idPedido()}`, {
        initialization: { paymentId },
        customization: { visual: this.visual() },
        callbacks: { onReady: () => this.carregando.set(false), onError: falha },
      });
      if (this.destroyRef.destroyed) brick.unmount();
      else this.statusBrick = brick;
    } catch {
      falha();
    }
  }

  private acompanhar(paymentId: string): void {
    timer(5000, 5000).pipe(
      exhaustMap(() => this.pedidos.sincronizarPagamento(this.idPedido(), paymentId).pipe(
        catchError(() => EMPTY),
      )),
      takeWhile((pagamento) => pagamento.status.nome === 'PENDENTE', true),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ status }) => {
      if (status.nome === 'PENDENTE') return;
      this.aguardando.set(false);
      if (status.nome === 'APROVADO') this.emitirAprovacao();
      else this.erro.set('Pagamento não aprovado.');
    });
  }

  private emitirAprovacao(): void {
    this.aprovadoEmitido = true;
    this.aprovado.emit();
  }

  private falhaBrick(mensagem: string): void {
    if (this.destroyRef.destroyed) return;
    this.carregando.set(false);
    this.erro.update((erro) => erro ?? mensagem);
  }
}
