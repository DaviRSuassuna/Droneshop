import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subscription, finalize, forkJoin } from 'rxjs';
import { EnderecoCliente, TIPO_PESSOA } from '../../../core/models/cliente.model';
import { CartaoSalvo } from '../../../core/models/compra.model';
import { ProblemDetail } from '../../../core/models/problem.model';
import { ClienteService } from '../../../core/services/cliente.service';
import { ContaService } from '../../../core/services/conta.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { aplicarMascara, somenteDigitos } from '../../../core/utils/documentos';
import { AccountMenu } from '../../../layout/storefront/account-menu/account-menu';
import { MascaraDirective } from '../../../shared/directives/mascara.directive';
import { ContaSessao } from '../conta-sessao';

@Component({
  selector: 'app-conta-pagamentos',
  imports: [AccountMenu, RouterLink, ReactiveFormsModule, MascaraDirective],
  providers: [ContaSessao],
  templateUrl: './conta-pagamentos.html',
  styleUrl: './conta-pagamentos.scss',
})
export class ContaPagamentos implements OnInit {
  protected readonly sessao = inject(ContaSessao);
  private readonly conta = inject(ContaService);
  private readonly clientes = inject(ClienteService);
  private readonly enderecosCliente = inject(EnderecoClienteService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dlgCartao');
  private consultaTitular?: Subscription;

  readonly cartoes = signal<CartaoSalvo[]>([]);
  protected readonly enderecosCobranca = signal<EnderecoCliente[] | null>(null);
  protected readonly carregandoTitular = signal(false);
  protected readonly salvando = signal(false);
  protected readonly mensagem = signal<string | null>(null);

  readonly form = this.fb.nonNullable.group({
    numero: ['', [Validators.required, Validators.pattern(/^(?:\d ?){13,19}$/)]],
    validade: ['', [Validators.required, Validators.pattern(/^(0[1-9]|1[0-2])\/\d{2}$/)]],
    cvv: ['', [Validators.required, Validators.pattern(/^\d{3,4}$/)]],
    nome: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(150)]],
    cpf: ['', [Validators.required, Validators.pattern(/^(?:\d{11}|\d{3}\.\d{3}\.\d{3}-\d{2})$/)]],
    telefone: ['', [Validators.required, Validators.pattern(/^\(\d{2}\) \d{4,5}-\d{4}$/)]],
    idEndereco: this.fb.control<number | null>(null, Validators.required),
  });

  ngOnInit(): void {
    this.sessao.carregar();
    this.carregar();
  }

  carregar(): void {
    this.conta.cartoes().subscribe((c) => this.cartoes.set(c));
  }

  abrir(): void {
    this.form.reset();
    this.mensagem.set(null);
    this.enderecosCobranca.set(null);
    this.carregandoTitular.set(true);
    this.dialogo().nativeElement.showModal();
    this.consultaTitular = forkJoin({
      perfil: this.clientes.perfil(),
      enderecos: this.enderecosCliente.listar(),
    }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.carregandoTitular.set(false)),
    ).subscribe({
      next: ({ perfil, enderecos }) => {
        this.form.patchValue({
          cpf: perfil.tipoPessoa.id === TIPO_PESSOA.PF ? perfil.documento : '',
          telefone: aplicarMascara(perfil.telefone ?? '', 'telefone'),
        });
        this.enderecosCobranca.set(enderecos.filter((endereco) => endereco.cobranca));
      },
      error: () => this.mensagem.set('Não foi possível carregar os dados do titular.'),
    });
  }

  fechar(): void {
    this.dialogo().nativeElement.close();
  }

  protected limparFormulario(): void {
    this.consultaTitular?.unsubscribe();
    this.form.reset();
  }

  salvar(): void {
    if (this.salvando() || this.carregandoTitular()) return;
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    const endereco = this.enderecosCobranca()?.find((e) => e.id === v.idEndereco);
    if (this.form.invalid || !endereco) {
      this.mensagem.set('Confira os dados do cartão e do titular.');
      return;
    }
    const [mesValidade, anoCurto] = v.validade.split('/');
    this.mensagem.set(null);
    this.salvando.set(true);
    this.conta
      .salvarCartao({
        cartao: {
          titular: v.nome.trim(),
          numero: somenteDigitos(v.numero),
          mesValidade,
          anoValidade: `20${anoCurto}`,
          cvv: v.cvv,
        },
        titular: {
          cpf: somenteDigitos(v.cpf),
          cep: somenteDigitos(endereco.cep),
          numeroEndereco: endereco.numero.trim(),
          telefone: somenteDigitos(v.telefone),
        },
      }).pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.salvando.set(false)),
      )
      .subscribe({
        next: () => {
          this.fechar();
          this.carregar();
        },
        error: (e: HttpErrorResponse) => {
          const p = e.error as ProblemDetail | null;
          this.mensagem.set(p?.errors?.[0]?.message ?? p?.detail ?? 'Não foi possível salvar o cartão.');
        },
      });
  }

  padrao(c: CartaoSalvo): void {
    this.conta.tornarPadrao(c.id).subscribe(() => this.carregar());
  }

  remover(c: CartaoSalvo): void {
    this.conta.excluirCartao(c.id).subscribe(() => this.carregar());
  }
}
