import { Component, OnInit, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AccountMenu } from '../../layout/storefront/account-menu/account-menu';
import { ContaSessao } from './conta-sessao';

@Component({
  selector: 'app-conta-layout',
  imports: [AccountMenu, RouterOutlet],
  providers: [ContaSessao],
  template: `
    <main>
      <div class="wrap account">
        <app-account-menu [conta]="sessao.resumo()" (sair)="sessao.sair()" />
        <router-outlet />
      </div>
    </main>
  `,
  styleUrl: './conta-layout.scss',
})
export class ContaLayout implements OnInit {
  protected readonly sessao = inject(ContaSessao);

  ngOnInit(): void {
    this.sessao.carregar();
  }
}
