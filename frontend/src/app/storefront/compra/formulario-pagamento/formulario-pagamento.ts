import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  afterRenderEffect,
  computed,
  inject,
  input,
  model,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { EMPTY, Observable, catchError, exhaustMap, firstValueFrom, takeWhile, timer } from 'rxjs';
import { METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PagamentoBrickRequest } from '../../../core/models/pagamento-brick.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import {
  CampoSeguro,
  MercadoPagoSdk,
  MercadoPagoSdkService,
  MetodoCartaoMp,
  TipoCampoSeguro,
} from '../../../core/services/mercado-pago-sdk.service';
import { reais } from '../../../core/utils/moeda';
import { opcoesParcelas, reaisInteiro } from '../../../core/utils/pagamento';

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

type ControleBrick = { unmount(): void };
type DadosPagamento = Omit<PagamentoBrickRequest, 'payer'> & {
  identification?: PagamentoBrickRequest['payer']['identification'];
};

@Component({
  selector: 'app-formulario-pagamento',
  imports: [RouterLink],
  templateUrl: './formulario-pagamento.html',
  styleUrl: './formulario-pagamento.scss',
})
export class FormularioPagamento implements OnDestroy {
  readonly idPedido = input<number | null>(null);
  readonly metodo = input.required<number>();
  readonly total = input.required<number>();
  readonly parcelas = model.required<number>();
  readonly aprovado = output<number>();

  private readonly sdk = inject(MercadoPagoSdkService);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly campos: CampoSeguro[] = [];
  private montagemCartao?: Promise<MercadoPagoSdk>;
  private bin: string | null = null;
  private consultaBandeira?: {
    buscar(): Promise<MetodoCartaoMp | null | undefined>;
    resultado: Promise<MetodoCartaoMp | null | undefined>;
  };
  private statusBrick?: ControleBrick;
  private idPagamento?: string;
  private readonly aprovadoEmitido = signal(false);

  readonly aguardando = signal(false);
  readonly enviando = signal(false);
  readonly ocupado = computed(() => this.enviando() || this.aguardando() || this.aprovadoEmitido());

  protected readonly METODO = METODO_PAGAMENTO;
  protected readonly reais = reais;
  protected readonly carregandoCartao = signal(false);
  protected readonly carregandoStatus = signal(false);
  protected readonly erro = signal<string | null>(null);
  protected readonly nome = signal('');
  protected readonly cpfCartao = signal('');
  protected readonly cpfBoleto = signal('');
  protected readonly opcoes = computed(() => {
    const total = this.total();
    const numeros = this.idPedido() === null ? opcoesParcelas(total) : [this.parcelas()];
    return numeros.map((n) => ({
      n,
      rotulo:
        n === 1
          ? `À vista · ${reaisInteiro(total)}`
          : `${n}× de ${reaisInteiro(total / n)} sem juros`,
    }));
  });

  constructor() {
    afterRenderEffect(() => {
      const metodo = this.metodo();
      this.erro.set(null);
      if (metodo === METODO_PAGAMENTO.CARTAO) {
        void this.carregarCartao().catch(() => {
          if (!this.destroyRef.destroyed && this.metodo() === METODO_PAGAMENTO.CARTAO) {
            this.erro.set('Não foi possível carregar os campos do cartão. Tente novamente.');
          }
        });
      }
    });
  }

  ngOnDestroy(): void {
    this.desmontarCartao();
    this.desmontarStatus();
  }

  async pagar(
    obterPedido: (parcelas: number | null) => Observable<{ id: number; email: string }>,
  ): Promise<void> {
    if (this.ocupado() || this.destroyRef.destroyed) return;
    this.enviando.set(true);
    this.erro.set(null);
    let mensagemFalha = 'Confira os dados do cartão e tente novamente.';
    try {
      const metodo = this.metodo();
      const parcelas = metodo === METODO_PAGAMENTO.CARTAO ? this.parcelas() : null;
      const faturamento = metodo === METODO_PAGAMENTO.FATURAMENTO_PJ;
      const dados = faturamento ? null : await this.prepararDados(metodo, parcelas);
      if ((!faturamento && !dados) || this.destroyRef.destroyed) return;

      mensagemFalha = 'Não foi possível concluir o pagamento. Tente novamente.';
      const pedido = await firstValueFrom(
        obterPedido(parcelas).pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (!pedido || this.destroyRef.destroyed) return;
      if (!dados) {
        const resultado = await firstValueFrom(
          this.pedidos
            .pagar(pedido.id, { idMetodo: metodo })
            .pipe(takeUntilDestroyed(this.destroyRef)),
          { defaultValue: null },
        );
        if (resultado && !this.destroyRef.destroyed) this.emitirAprovacao(pedido.id);
        return;
      }

      const { identification, ...pagamento } = dados;
      const resultado = await firstValueFrom(
        this.pedidos
          .pagarComBrick(pedido.id, {
            ...pagamento,
            payer: identification
              ? { email: pedido.email, identification }
              : { email: pedido.email },
          })
          .pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (!resultado || this.destroyRef.destroyed) return;

      switch (resultado.status.nome) {
        case 'APROVADO':
          this.emitirAprovacao(pedido.id);
          break;
        case 'PENDENTE':
          this.aguardando.set(true);
          if (metodo !== METODO_PAGAMENTO.CARTAO) {
            this.idPagamento = resultado.idPagamentoGateway;
            void this.montarStatus(resultado.idPagamentoGateway);
          }
          this.acompanhar(pedido.id, resultado.idPagamentoGateway);
          break;
        default:
          this.erro.set(
            MOTIVOS_RECUSA.get(resultado.detalheStatus ?? '') ??
              'Pagamento não aprovado. Confira os dados e tente novamente.',
          );
      }
    } catch (erro: unknown) {
      if (this.destroyRef.destroyed) return;
      const problema =
        erro instanceof HttpErrorResponse ? (erro.error as ProblemDetail | null) : null;
      this.erro.set(problema?.errors?.[0]?.message ?? problema?.detail ?? mensagemFalha);
    } finally {
      this.enviando.set(false);
    }
  }

  private async prepararDados(
    metodo: number,
    parcelas: number | null,
  ): Promise<DadosPagamento | null> {
    if (metodo === METODO_PAGAMENTO.PIX) return { paymentMethodId: 'pix' };

    const boleto = metodo === METODO_PAGAMENTO.BOLETO;
    const cpf = (boleto ? this.cpfBoleto() : this.cpfCartao()).replace(/\D/g, '');
    if (cpf.length !== 11) {
      this.erro.set('Informe um CPF com 11 dígitos.');
      return null;
    }
    const identification = { type: 'CPF', number: cpf };
    if (boleto) return { paymentMethodId: 'bolbradesco', identification };

    const nome = this.nome().trim();
    if (!nome) {
      this.erro.set('Informe o nome impresso no cartão.');
      return null;
    }

    const mp = await this.carregarCartao();
    const bin = this.bin;
    const consulta = this.consultaBandeira;
    const resultado = await consulta?.resultado;
    const bandeira =
      resultado === undefined && consulta && this.bin === bin && !this.destroyRef.destroyed
        ? await (consulta.resultado = consulta.buscar())
        : resultado;
    if (!bin || !bandeira || this.bin !== bin || this.destroyRef.destroyed) {
      this.erro.set('Confira o número do cartão e tente novamente.');
      return null;
    }

    const paymentMethodId = bandeira.id;
    const exigeEmissor = bandeira.additional_info_needed?.includes('issuer_id');
    const issuerId = exigeEmissor
      ? (await mp.getIssuers({ paymentMethodId, bin }))[0]?.id
      : bandeira.issuer?.id;
    if ((exigeEmissor && issuerId == null) || this.bin !== bin || this.destroyRef.destroyed) {
      throw new Error('Emissor do cartão indisponível.');
    }
    const token = await mp.fields.createCardToken({
      cardholderName: nome,
      identificationType: 'CPF',
      identificationNumber: cpf,
    });
    if (!token?.id || this.bin !== bin) throw new Error('Token do cartão indisponível.');
    return {
      token: token.id,
      paymentMethodId,
      issuerId: issuerId?.toString(),
      installments: parcelas,
      identification,
    };
  }

  private carregarCartao(): Promise<MercadoPagoSdk> {
    if (this.montagemCartao) return this.montagemCartao;

    this.carregandoCartao.set(true);
    this.montagemCartao = this.sdk
      .carregar()
      .then((mp) => {
        if (this.destroyRef.destroyed) return mp;
        const numero = this.montarCampo(
          mp,
          'cardNumber',
          'Número do cartão',
          '0000 0000 0000 0000',
        );
        this.montarCampo(mp, 'expirationDate', 'Validade', 'MM/AA');
        const cvv = this.montarCampo(mp, 'securityCode', 'CVV', '123');
        numero.on('binChange', ({ bin }) => {
          if (this.destroyRef.destroyed || this.bin === bin) return;
          this.bin = bin;
          if (!bin) {
            this.consultaBandeira = undefined;
            return;
          }
          const buscar = () => this.buscarBandeira(mp, bin, numero, cvv);
          this.consultaBandeira = { buscar, resultado: buscar() };
        });
        return mp;
      })
      .catch((erro: unknown) => {
        this.desmontarCartao();
        this.montagemCartao = undefined;
        throw erro;
      })
      .finally(() => this.carregandoCartao.set(false));
    return this.montagemCartao;
  }

  private montarCampo(
    mp: MercadoPagoSdk,
    tipo: TipoCampoSeguro,
    srLabel: string,
    placeholder: string,
  ): CampoSeguro {
    const estilos = getComputedStyle(this.elemento.nativeElement);
    const campo = mp.fields.create(tipo, {
      placeholder,
      srLabel,
      ariaRequired: true,
      style: {
        color: estilos.getPropertyValue('--ink').trim(),
        placeholderColor: estilos.getPropertyValue('--mute').trim(),
        fontFamily: estilos.getPropertyValue('--body').trim(),
        fontSize: estilos.fontSize,
        height: '100%',
        width: '100%',
      },
      customFonts: [
        { src: 'https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500&display=swap' },
      ],
    });
    this.campos.push(campo);
    return campo.mount(`pagamento-${tipo}`);
  }

  private async buscarBandeira(
    mp: MercadoPagoSdk,
    bin: string,
    numero: CampoSeguro,
    cvv: CampoSeguro,
  ): Promise<MetodoCartaoMp | null | undefined> {
    try {
      const { results } = await mp.getPaymentMethods({ bin });
      if (this.destroyRef.destroyed || this.bin !== bin) return;
      const bandeira = results.find((resultado) => resultado.payment_type_id === 'credit_card');
      const settings = bandeira?.settings?.[0];
      if (settings) {
        numero.update({ settings: settings.card_number });
        cvv.update({ settings: settings.security_code });
      }
      return bandeira ?? null;
    } catch {
      return undefined;
    }
  }

  private desmontarCartao(): void {
    for (const campo of this.campos.splice(0)) campo.unmount();
    this.bin = null;
    this.consultaBandeira = undefined;
  }

  private async montarStatus(paymentId: string): Promise<void> {
    const atual = () => !this.destroyRef.destroyed && this.idPagamento === paymentId;
    const falha = () => {
      if (!atual()) return;
      this.carregandoStatus.set(false);
      this.erro.set('Não foi possível exibir os dados do pagamento.');
    };
    this.carregandoStatus.set(true);
    try {
      const mp = await this.sdk.carregar();
      if (!atual()) return;
      const estilos = getComputedStyle(this.elemento.nativeElement);
      const cor = (token: string) => estilos.getPropertyValue(token).trim();
      const brick = await mp.bricks().create('statusScreen', 'status-pagamento', {
        initialization: { paymentId },
        customization: {
          visual: {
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
          },
        },
        callbacks: {
          onReady: () => {
            if (atual()) this.carregandoStatus.set(false);
          },
          onError: falha,
        },
      });
      if (atual()) this.statusBrick = brick;
      else brick.unmount();
    } catch {
      falha();
    }
  }

  private acompanhar(idPedido: number, paymentId: string): void {
    timer(5000, 5000)
      .pipe(
        exhaustMap(() =>
          this.pedidos.sincronizarPagamento(idPedido, paymentId).pipe(catchError(() => EMPTY)),
        ),
        takeWhile((pagamento) => pagamento.status.nome === 'PENDENTE', true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ status }) => {
        if (status.nome === 'PENDENTE') return;
        this.desmontarStatus();
        this.aguardando.set(false);
        if (status.nome === 'APROVADO') this.emitirAprovacao(idPedido);
        else this.erro.set('Pagamento não aprovado. Tente novamente.');
      });
  }

  private desmontarStatus(): void {
    this.idPagamento = undefined;
    this.carregandoStatus.set(false);
    this.statusBrick?.unmount();
    this.statusBrick = undefined;
  }

  private emitirAprovacao(idPedido: number): void {
    this.aprovadoEmitido.set(true);
    this.aprovado.emit(idPedido);
  }
}
