import { AuthService } from '../../../core/services/auth.service';
import { AccountMenu } from '../../../layout/storefront/account-menu/account-menu';
import { ContaSessao } from '../conta-sessao';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ContaService } from '../../../core/services/conta.service';
import { PERFIL_PILOTO, PerfilCliente } from '../../../core/models/cliente.model';
import { DroneDaConta } from '../../../core/models/compra.model';
import { PreferenciaNotificacaoService } from '../../../core/services/preferencia-notificacao.service';
import { ProblemDetail } from '../../../core/models/problem.model';
import { ClienteService } from '../../../core/services/cliente.service';
import { MascaraDirective } from '../../../shared/directives/mascara.directive';
import { somenteDigitos } from '../../../core/utils/documentos';
import { formatarTelefone } from '../../../shared/pipes/telefone.pipe';

/** "Minha conta > Perfil e dados" (protótipo 02, conta-perfil.html). */
@Component({
  selector: 'app-conta-perfil',
  imports: [AccountMenu, ReactiveFormsModule, RouterLink, MascaraDirective],
  providers: [ContaSessao],
  templateUrl: './conta-perfil.html',
  styleUrl: './conta-perfil.scss',
})
export class ContaPerfil implements OnInit {
  protected readonly sessao = inject(ContaSessao);
  private readonly clientes = inject(ClienteService);
  private readonly fb = inject(FormBuilder);
  private readonly dialogoSenha = viewChild.required<ElementRef<HTMLDialogElement>>('dlgSenha');

  private readonly auth = inject(AuthService);
  private readonly conta = inject(ContaService);
  private readonly router = inject(Router);
  readonly perfil = signal<PerfilCliente | null>(null);
  readonly salvando = signal(false);
  readonly mensagem = signal<{ texto: string; ok: boolean } | null>(null);
  readonly mensagemSenha = signal<{ texto: string; ok: boolean } | null>(null);
  private readonly preferencias = inject(PreferenciaNotificacaoService);
  readonly drones = signal<DroneDaConta[]>([]);
  /** Preferência MARKETING (#42): a caixa "Quero receber novidades" do protótipo. */
  readonly novidades = signal(false);
  private novidadesSalvas = false;
  /** Campos de senha com o "olho" ligado. */
  readonly mostrar = signal(new Set<string>());

  readonly perfisPiloto = [
    { id: PERFIL_PILOTO.PROFISSIONAL, nome: 'Profissional', descricao: 'Registro SISANT ativo' },
    { id: PERFIL_PILOTO.RECREATIVO, nome: 'Recreativo', descricao: 'Lazer e viagens' },
    { id: PERFIL_PILOTO.CORPORATIVO, nome: 'Corporativo', descricao: 'Compra por CNPJ' },
  ];

  readonly form = this.fb.nonNullable.group({
    nome: ['', [Validators.required, Validators.maxLength(120)]],
    telefone: ['', Validators.required],
    dataNascimento: ['', Validators.pattern(/^(\d{2}\/\d{2}\/\d{4})?$/)],
    idPerfilPiloto: [null as number | null],
  });

  readonly formSenha = this.fb.nonNullable.group({
    senhaAtual: ['', Validators.required],
    senhaNova: ['', [Validators.required, Validators.minLength(8)]],
    confirmar: ['', Validators.required],
  });

  private readonly senhaNova = toSignal(this.formSenha.controls.senhaNova.valueChanges, {
    initialValue: '',
  });
  /** Regras da nova senha acendendo enquanto digita (protótipo: #pwRules). */
  readonly regras = computed(() => {
    const s = this.senhaNova() ?? '';
    return { tamanho: s.length >= 8, letra: /[A-Za-zÀ-ÿ]/.test(s), numero: /\d/.test(s) };
  });
  readonly senhaAlterada = computed(() => {
    const quando = this.perfil()?.senhaAlteradaEm;
    if (!quando) return 'Use pelo menos 8 caracteres, com letras e números';
    const dias = Math.floor((Date.now() - new Date(quando).getTime()) / 86400000);
    if (dias < 1) return 'Alterada hoje';
    if (dias < 30) return `Alterada há ${dias} ${dias === 1 ? 'dia' : 'dias'}`;
    const meses = Math.floor(dias / 30);
    return `Alterada há ${meses} ${meses === 1 ? 'mês' : 'meses'}`;
  });

  ngOnInit(): void {
    this.clientes.perfil().subscribe((p) => {
      this.perfil.set(p);
      this.sessao.resumo.set({ nome: p.nome, detalhe: p.email });
      this.form.patchValue({
        nome: p.nome ?? '',
        telefone: formatarTelefone(p.telefone),
        dataNascimento: p.dataNascimento ? this.dataBr(p.dataNascimento) : '',
        idPerfilPiloto: p.perfilPiloto?.id ?? null,
      });
    });
    this.conta.drones().subscribe({ next: (d) => this.drones.set(d), error: () => this.drones.set([]) });
    this.preferencias.listar().subscribe({
      next: (l) => {
        this.novidadesSalvas = !!l.find((x) => x.tipoNotificacao === 'MARKETING')?.habilitado;
        this.novidades.set(this.novidadesSalvas);
      },
      error: () => this.novidades.set(false),
    });
  }

  /** AAAA-MM-DD -> DD/MM/AAAA sem passar por Date (evita o deslocamento de fuso). */
  dataBr(iso: string): string {
    const [a, m, d] = iso.slice(0, 10).split('-');
    return `${d}/${m}/${a}`;
  }

  mesAno(iso: string): string {
    const [a, m] = iso.slice(0, 10).split('-');
    return `${m}/${a}`;
  }

  alternarSenha(campo: string): void {
    this.mostrar.update((s) => {
      const n = new Set(s);
      if (n.has(campo)) n.delete(campo);
      else n.add(campo);
      return n;
    });
  }

  /** Documento mascarado: só o miolo aparece (o documento não muda pela tela). */
  documentoOculto(): string {
    const d = this.perfil()?.documento ?? '';
    if (d.length === 11) return `•••.${d.slice(3, 6)}.${d.slice(6, 9)}-••`;
    if (d.length === 14) return `••.${d.slice(2, 5)}.${d.slice(5, 8)}/${d.slice(8, 12)}-••`;
    return d;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    const [d, m, a] = v.dataNascimento.split('/');
    this.salvando.set(true);
    if (this.novidades() !== this.novidadesSalvas) {
      const habilitado = this.novidades();
      this.preferencias
        .salvar([{ tipoNotificacao: 'MARKETING', habilitado }])
        .subscribe({ next: () => (this.novidadesSalvas = habilitado) });
    }
    this.clientes
      .alterarPerfil({
        nome: v.nome.trim(),
        telefone: somenteDigitos(v.telefone),
        dataNascimento: v.dataNascimento ? `${a}-${m}-${d}` : null,
        idPerfilPiloto: v.idPerfilPiloto,
      })
      .subscribe({
        next: () => {
          this.salvando.set(false);
          this.perfil.update((p) => (p ? { ...p, nome: v.nome.trim() } : p));
          this.sessao.renomear(v.nome.trim());
          this.mensagem.set({ texto: 'Dados salvos.', ok: true });
        },
        error: (e: HttpErrorResponse) => {
          this.salvando.set(false);
          this.mensagem.set({ texto: this.textoErro(e), ok: false });
        },
      });
  }

  readonly excluindo = signal(false);
  readonly senhaExclusao = signal('');
  readonly erroExclusao = signal<string | null>(null);

  /** Exclusão com anonimização (#46): depois, a sessão acaba e o login antigo deixa de valer. */
  excluirConta(): void {
    this.conta.excluirConta(this.senhaExclusao()).subscribe({
      next: () => {
        this.auth.limparSessao();
        void this.router.navigateByUrl('/');
      },
      error: (e: HttpErrorResponse) => this.erroExclusao.set(this.textoErro(e)),
    });
  }

  abrirSenha(): void {
    this.formSenha.reset();
    this.mensagemSenha.set(null);
    this.dialogoSenha().nativeElement.showModal();
  }

  fecharSenha(): void {
    this.dialogoSenha().nativeElement.close();
  }

  trocarSenha(): void {
    this.formSenha.markAllAsTouched();
    const v = this.formSenha.getRawValue();
    if (this.formSenha.invalid) {
      this.mensagemSenha.set({
        texto: 'A nova senha precisa de pelo menos 8 caracteres.',
        ok: false,
      });
      return;
    }
    if (v.senhaNova !== v.confirmar) {
      this.mensagemSenha.set({ texto: 'As senhas não conferem.', ok: false });
      return;
    }
    const r = this.regras();
    if (!r.letra || !r.numero) {
      this.mensagemSenha.set({ texto: 'Use letras e números na nova senha.', ok: false });
      return;
    }
    this.clientes.trocarSenha({ senhaAtual: v.senhaAtual, senhaNova: v.senhaNova }).subscribe({
      next: () => {
        this.perfil.update((p) => (p ? { ...p, senhaAlteradaEm: new Date().toISOString() } : p));
        this.fecharSenha();
        this.mensagem.set({ texto: 'Senha atualizada.', ok: true });
      },
      error: (e: HttpErrorResponse) =>
        this.mensagemSenha.set({ texto: this.textoErro(e), ok: false }),
    });
  }

  private textoErro(e: HttpErrorResponse): string {
    const p = e.error as ProblemDetail | null;
    return p?.errors?.[0]?.message ?? p?.detail ?? 'Não foi possível salvar. Tente novamente.';
  }
}
