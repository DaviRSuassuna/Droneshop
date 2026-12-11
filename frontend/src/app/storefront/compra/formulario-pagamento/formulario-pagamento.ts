import { HttpErrorResponse } from '@angular/common/http';
import {
  Component, DestroyRef, computed, effect, inject, input, linkedSignal, model, output, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { EMPTY, Observable, Subscription, catchError, exhaustMap, firstValueFrom, timer } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PerfilCliente } from '../../../core/models/cliente.model';
import { CartaoSalvo, METODO_PAGAMENTO } from '../../../core/models/compra.model';
import { PagamentoCheckoutRequest } from '../../../core/models/pagamento-checkout.model';
import { EnderecoPedido } from '../../../core/models/pedido.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { ClienteService } from '../../../core/services/cliente.service';
import { ContaPedidoService } from '../../../core/services/conta-pedido.service';
import { ContaService } from '../../../core/services/conta.service';
import { aplicarMascara, cnpjValido, formatarCpfOuCnpj, somenteDigitos } from '../../../core/utils/documentos';
import { reais } from '../../../core/utils/moeda';
import { opcoesParcelas, reaisInteiro } from '../../../core/utils/pagamento';
import { InclinacaoCartaoDirective } from '../../../shared/directives/inclinacao-cartao.directive';

const BANDEIRAS: ReadonlyArray<{ prefixo: RegExp; nome: string }> = [
  { prefixo: /^4/, nome: 'Visa' },
  { prefixo: /^(5[1-5]|222[1-9]|22[3-9]\d|2[3-6]\d{2}|27[01]\d|2720)/, nome: 'Mastercard' },
  { prefixo: /^3[47]/, nome: 'American Express' },
];

interface PagamentoPendente {
  idPedido: number;
  idGateway: string;
  pix: { codigo: string; imagem: string } | null;
}

@Component({
  selector: 'app-formulario-pagamento',
  imports: [RouterLink, InclinacaoCartaoDirective],
  templateUrl: './formulario-pagamento.html',
  styleUrl: './formulario-pagamento.scss',
})
export class FormularioPagamento {
  private readonly avisos = inject(AvisoService);
  readonly idPedido = input<number | null>(null);
  readonly metodo = input.required<number>();
  readonly total = input.required<number>();
  readonly parcelas = model.required<number>();
  readonly endereco = input<Pick<EnderecoPedido, 'cep' | 'numero'> | null>(null);
  readonly aprovado = output<number>();

  private readonly clientes = inject(ClienteService);
  private readonly pedidos = inject(ContaPedidoService);
  private readonly conta = inject(ContaService);
  private readonly destroyRef = inject(DestroyRef);
  private acompanhamento?: Subscription;
  private consultouCartoes = false;
  private readonly aprovadoEmitido = signal(false);
  private readonly pendente = signal<PagamentoPendente | null>(null);
  private readonly cpfEditado = signal<string | null>(null);
  private readonly documentoPagadorEditado = signal<string | null>(null);

  readonly enviando = signal(false);
  readonly aguardando = computed(() => this.pendente() !== null);
  readonly ocupado = computed(() => this.enviando() || this.aguardando() || this.aprovadoEmitido());

  protected readonly METODO = METODO_PAGAMENTO;
  protected readonly reais = reais;
  protected readonly permiteSimularPix = environment.simularPix;
  protected readonly erro = signal<string | null>(null);
  protected readonly erroDocumentoPagador = signal<string | null>(null);
  protected readonly cartoes = signal<CartaoSalvo[] | null>(null);
  protected readonly falhouPagamento = signal(false);
  protected readonly idCartaoSalvo = linkedSignal(() => this.cartoes()?.find((c) => c.padrao)?.id ?? null);
  protected readonly perfil = signal<PerfilCliente | null>(null);
  protected readonly carregandoPerfil = signal(false);
  protected readonly numero = signal('');
  protected readonly nome = signal('');
  protected readonly validade = signal('');
  protected readonly cvv = signal('');
  protected readonly telefone = signal('');
  protected readonly salvarCartao = signal(false);
  protected readonly pix = computed(() => this.pendente()?.pix ?? null);
  protected readonly simulandoPix = signal(false);
  protected readonly avisoCopia = signal('');
  protected readonly telefonePerfil = computed(() => somenteDigitos(this.perfil()?.telefone));
  protected readonly documentoPagador = computed(() =>
    this.documentoPagadorEditado() ?? formatarCpfOuCnpj(this.perfil()?.documento ?? ''),
  );
  protected readonly cpf = computed(() => {
    const documento = somenteDigitos(this.perfil()?.documento);
    return this.cpfEditado() ??
      (documento.length === 11 ? aplicarMascara(documento, 'cpf') : '');
  });
  protected readonly bandeira = computed(() =>
    BANDEIRAS.find(({ prefixo }) => prefixo.test(somenteDigitos(this.numero())))?.nome,
  );
  protected readonly opcoes = computed(() => {
    const total = this.total();
    const numeros = this.idPedido() === null ? opcoesParcelas(total) : [this.parcelas()];
    return numeros.map((n) => ({
      n,
      rotulo: n === 1 ? 'À vista · ' + reaisInteiro(total) : n + '× de ' + reaisInteiro(total / n) + ' sem juros',
    }));
  });

  constructor() {
    effect(() => {
      const metodo = this.metodo();
      this.erro.set(null);
      this.erroDocumentoPagador.set(null);
      this.falhouPagamento.set(false);
      if (metodo === METODO_PAGAMENTO.CARTAO && !this.consultouCartoes) {
        this.consultouCartoes = true;
        this.conta.cartoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
          next: (cartoes) => this.cartoes.set(cartoes),
          error: (e) => {
            this.cartoes.set([]);
            this.avisos.mostrarErro(e, 'Não foi possível carregar os cartões salvos.');
          },
        });
      }
    });
    effect(() => {
      const metodo = this.metodo();
      if (metodo === METODO_PAGAMENTO.PIX ||
        (metodo === METODO_PAGAMENTO.CARTAO && this.cartoes() !== null && this.idCartaoSalvo() === null)) {
        untracked(() => this.carregarPerfil());
      }
    });
  }

  protected escolherCartao(id: number | null): void {
    this.erro.set(null);
    this.falhouPagamento.set(false);
    this.idCartaoSalvo.set(id);
    if (id !== null) this.limparCartao();
  }

  private carregarPerfil(): void {
    if (this.perfil() || this.carregandoPerfil()) return;
    this.erro.set(null);
    this.carregandoPerfil.set(true);
    this.clientes.perfil().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (perfil) => this.perfil.set(perfil),
      error: (e) => {
        this.carregandoPerfil.set(false);
        if (this.metodo() === METODO_PAGAMENTO.CARTAO) {
          this.avisos.mostrarErro(e, 'Não foi possível carregar os dados do titular.');
        }
      },
      complete: () => this.carregandoPerfil.set(false),
    });
  }

  protected formatarNumero(campo: HTMLInputElement): void {
    campo.value = somenteDigitos(campo.value).slice(0, 19).replace(/(\d{4})(?=\d)/g, '$1 ');
    this.numero.set(campo.value);
  }

  protected formatarValidade(campo: HTMLInputElement): void {
    campo.value = somenteDigitos(campo.value).slice(0, 4).replace(/^(\d{2})(\d)/, '$1/$2');
    this.validade.set(campo.value);
  }

  protected formatarCvv(campo: HTMLInputElement): void {
    campo.value = somenteDigitos(campo.value).slice(0, 4);
    this.cvv.set(campo.value);
  }

  protected formatarCpf(campo: HTMLInputElement): void {
    campo.value = aplicarMascara(campo.value, 'cpf');
    this.cpfEditado.set(campo.value);
  }

  protected formatarDocumentoPagador(campo: HTMLInputElement): void {
    campo.value = formatarCpfOuCnpj(campo.value);
    this.documentoPagadorEditado.set(campo.value);
    this.erroDocumentoPagador.set(null);
  }

  protected formatarTelefone(campo: HTMLInputElement): void {
    campo.value = aplicarMascara(campo.value, 'telefone');
    this.telefone.set(campo.value);
  }

  async pagar(obterPedido: (parcelas: number | null) => Observable<number>): Promise<void> {
    if (this.ocupado() || this.destroyRef.destroyed) return;
    this.erro.set(null);
    this.erroDocumentoPagador.set(null);
    this.falhouPagamento.set(false);
    const dados = this.prepararPagamento();
    if (!dados) return;

    this.enviando.set(true);
    try {
      const parcelas = dados.metodo === 'CARTAO_CREDITO' ? dados.parcelas : null;
      const id = await firstValueFrom(
        obterPedido(parcelas).pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (id === null || this.destroyRef.destroyed) return;

      const resposta = await firstValueFrom(
        this.pedidos.pagarCheckout(id, dados).pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (!resposta || this.destroyRef.destroyed) return;

      const { status, idPagamentoGateway, detalheStatus, qrCode, qrCodeBase64 } = resposta;
      if (status.nome === 'APROVADO') {
        this.emitirAprovacao(id);
      } else if (status.nome === 'PENDENTE' && idPagamentoGateway) {
        this.limparCartao();
        this.avisoCopia.set('');
        const pix = dados.metodo === 'PIX' && qrCode && qrCodeBase64
          ? { codigo: qrCode, imagem: qrCodeBase64 }
          : null;
        this.pendente.set({ idPedido: id, idGateway: idPagamentoGateway, pix });
        this.acompanhar(id, idPagamentoGateway);
      } else {
        this.falhouPagamento.set(true);
        this.avisos.mostrar(detalheStatus || 'Pagamento não aprovado. Confira os dados e tente novamente.', 'erro');
      }
    } catch (erro: unknown) {
      if (!this.destroyRef.destroyed) {
        this.falhouPagamento.set(true);
        const campo = dados.metodo === 'PIX' && erro instanceof HttpErrorResponse && erro.status === 400
          ? (erro.error as ProblemDetail | null)?.errors?.find(({ field }) => field === 'documentoPagador')
          : undefined;
        if (campo) {
          this.erroDocumentoPagador.set(campo.message);
        } else {
          this.avisos.mostrarErro(erro, 'Não foi possível concluir o pagamento. Tente novamente.',
            (mensagem) => this.erro.set(mensagem));
        }
      }
    } finally {
      this.enviando.set(false);
    }
  }

  protected async copiarPix(campo: HTMLTextAreaElement): Promise<void> {
    try {
      await navigator.clipboard.writeText(campo.value);
      this.avisoCopia.set('Código Pix copiado.');
    } catch {
      campo.focus();
      campo.select();
      this.avisoCopia.set('Código selecionado. Copie para pagar.');
    }
  }

  protected async simularPix(): Promise<void> {
    const pendente = this.pendente();
    if (!this.permiteSimularPix || !pendente?.pix || this.simulandoPix()) return;

    this.erro.set(null);
    this.simulandoPix.set(true);
    try {
      const resposta = await firstValueFrom(
        this.pedidos.simularPix(pendente.idPedido).pipe(takeUntilDestroyed(this.destroyRef)),
        { defaultValue: null },
      );
      if (resposta && this.pendente() === pendente) {
        this.atualizarStatus(pendente.idPedido, resposta.status.nome);
      }
    } catch (erro: unknown) {
      if (this.pendente() === pendente) {
        this.avisos.mostrarErro(erro, 'Não foi possível simular o pagamento. Tente novamente.',
          (mensagem) => this.erro.set(mensagem));
      }
    } finally {
      this.simulandoPix.set(false);
    }
  }

  private prepararPagamento(): PagamentoCheckoutRequest | null {
    if (this.metodo() === METODO_PAGAMENTO.PIX) {
      const documentoPagador = somenteDigitos(this.documentoPagador());
      if (!documentoPagador) {
        this.erroDocumentoPagador.set('Informe o CPF ou CNPJ do pagador.');
        return null;
      }
      if (documentoPagador.length !== 11 && !cnpjValido(documentoPagador)) {
        this.erroDocumentoPagador.set('Confira o CPF ou CNPJ do pagador.');
        return null;
      }
      return { metodo: 'PIX', documentoPagador };
    }
    if (this.metodo() !== METODO_PAGAMENTO.CARTAO || this.cartoes() === null) return null;
    const idCartaoSalvo = this.idCartaoSalvo();
    if (idCartaoSalvo !== null) {
      return { metodo: 'CARTAO_CREDITO', parcelas: this.parcelas(), idCartaoSalvo };
    }
    if (!this.perfil()) {
      this.carregarPerfil();
      return null;
    }

    const numero = somenteDigitos(this.numero());
    const titular = this.nome().trim();
    const [mesValidade, anoCurto] = this.validade().split('/');
    const anoValidade = '20' + anoCurto;
    const agora = new Date();
    const vencido = Number(anoValidade) * 12 + Number(mesValidade) <
      agora.getFullYear() * 12 + agora.getMonth() + 1;
    const cvv = this.cvv();
    const cpf = somenteDigitos(this.cpf());
    const telefone = this.telefonePerfil() || somenteDigitos(this.telefone());
    const endereco = this.endereco();
    const cep = somenteDigitos(endereco?.cep);
    const numeroEndereco = endereco?.numero.trim();

    if (!/^\d{13,19}$/.test(numero)) this.erro.set('Confira o número do cartão.');
    else if (!titular) this.erro.set('Informe o nome impresso no cartão.');
    else if (!/^(0[1-9]|1[0-2])$/.test(mesValidade) || !/^\d{2}$/.test(anoCurto) || vencido)
      this.erro.set('Confira a data de validade do cartão.');
    else if (!/^\d{3,4}$/.test(cvv)) this.erro.set('Confira o código de segurança do cartão.');
    else if (cpf.length !== 11) this.erro.set('Informe um CPF com 11 dígitos.');
    else if (!/^\d{10,11}$/.test(telefone)) this.erro.set('Confira o telefone no perfil ou informe-o com DDD.');
    else if (cep.length !== 8 || !numeroEndereco) this.erro.set('Confira o endereço de entrega do pedido.');
    else {
      return {
        metodo: 'CARTAO_CREDITO',
        parcelas: this.parcelas(),
        cartao: { titular, numero, mesValidade, anoValidade, cvv },
        salvarCartao: this.salvarCartao(),
        titular: { cpf, cep, numeroEndereco, telefone },
      };
    }
    return null;
  }

  private acompanhar(idPedido: number, idGateway: string): void {
    this.acompanhamento = timer(5000, 5000).pipe(
      exhaustMap(() => this.simulandoPix()
        ? EMPTY
        : this.pedidos.sincronizarPagamento(idPedido, idGateway).pipe(catchError(() => EMPTY))),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ status }) => this.atualizarStatus(idPedido, status.nome));
  }

  private atualizarStatus(idPedido: number, status: string): void {
    if (status === 'PENDENTE') return;
    this.acompanhamento?.unsubscribe();
    this.pendente.set(null);
    if (status === 'APROVADO') this.emitirAprovacao(idPedido);
    else {
      this.falhouPagamento.set(true);
      this.avisos.mostrar('Pagamento não aprovado. Tente novamente.', 'erro');
    }
  }

  private limparCartao(): void {
    this.numero.set('');
    this.validade.set('');
    this.cvv.set('');
  }

  private emitirAprovacao(idPedido: number): void {
    this.limparCartao();
    this.aprovadoEmitido.set(true);
    this.aprovado.emit(idPedido);
  }
}
