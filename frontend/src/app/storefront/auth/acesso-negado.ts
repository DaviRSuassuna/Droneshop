import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { PAPEIS_PAINEL } from '../../core/models/auth.model';
import { AuthService } from '../../core/services/auth.service';
import { sairParaEntrar } from '../../core/utils/sair-para-entrar';

@Component({
  selector: 'app-acesso-negado',
  imports: [RouterLink],
  template: `
    <main class="wrap">
      <section aria-labelledby="titulo-acesso">
        <h1 id="titulo-acesso">Acesso negado</h1>
        <p>Sua conta não tem permissão para acessar esta página.</p>
        @if (auth.autenticado() && (conta()?.email || conta()?.nome); as identidade) {
          <p class="identidade">Você entrou como {{ identidade }}</p>
        }
        <div class="acoes">
          <button class="btn p" type="button" [disabled]="saindo()" (click)="sairDaConta()">
            Sair e entrar com outra conta
          </button>
          @if (podeAbrirPainel()) {
            <a class="btn" routerLink="/admin">Ir para o painel</a>
          }
          <a class="btn" routerLink="/">Voltar para a loja</a>
        </div>
      </section>
    </main>
  `,
  styles: `
    section {
      margin-block: clamp(26px, 6vw, 88px);
      padding: clamp(24px, 5vw, 40px);
      border: 1px solid var(--line);
      border-radius: 16px;
      background: var(--bg2);
      text-align: center;
    }
    h1 {
      margin: 0;
      font: 300 clamp(30px, 5vw, 58px)/1.1 var(--display);
      color: var(--ink);
    }
    p {
      margin-block: 12px 26px;
      color: var(--ink2);
    }
    .identidade {
      overflow-wrap: anywhere;
    }
    .acoes {
      display: flex;
      flex-wrap: wrap;
      justify-content: center;
      gap: 1em;
    }
    .acoes .btn {
      max-inline-size: 100%;
      white-space: normal;
    }
  `,
})
export class AcessoNegado {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly saindo = signal(false);
  protected readonly conta = toSignal(
    this.auth.autenticado() ? this.auth.eu().pipe(catchError(() => of(null))) : of(null),
    { initialValue: null },
  );

  protected podeAbrirPainel(): boolean {
    return PAPEIS_PAINEL.some((papel) => this.auth.temPapel(papel));
  }

  protected sairDaConta(): void {
    if (this.saindo()) return;
    this.saindo.set(true);
    sairParaEntrar(this.auth, this.router);
  }
}
