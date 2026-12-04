import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BrilhoCardsDirective } from '../../shared/directives/brilho-cards.directive';
import { AdminNav } from './admin-nav/admin-nav';

// Moldura das telas do painel: navegação compartilhada e conteúdo de cada rota no outlet.
// Os efeitos do protótipo 02 (admin-fx) vêm de styles/efeitos-admin; o brilho dos cards
// precisa do ponteiro, por isso a diretiva fica aqui.
@Component({
  selector: 'app-admin-layout',
  imports: [AdminNav, RouterOutlet],
  hostDirectives: [BrilhoCardsDirective],
  // Sprite de ícones do protótipo do admin (admin/*.html): as telas usam <use href="#i-...">.
  template: `<svg width="0" height="0" style="position: absolute" aria-hidden="true">
      <symbol id="i-search" viewBox="0 0 24 24"><circle cx="11" cy="11" r="7" /><path d="m20 20-3.5-3.5" /></symbol>
      <symbol id="i-plus" viewBox="0 0 24 24"><path d="M12 5v14M5 12h14" /></symbol>
      <symbol id="i-down" viewBox="0 0 24 24"><path d="M12 4v12M7 11l5 5 5-5M5 20h14" /></symbol>
      <symbol id="i-filter" viewBox="0 0 24 24"><path d="M4 6h16M7 12h10M10 18h4" /></symbol>
      <symbol id="i-print" viewBox="0 0 24 24"><path d="M7 9V4h10v5M7 17H5v-6h14v6h-2M7 14h10v6H7z" /></symbol>
      <symbol id="i-up" viewBox="0 0 24 24"><path d="M12 16V4M7 9l5-5 5 5M5 20h14" /></symbol>
    </svg>
    <app-admin-nav /><router-outlet />
    <p class="gut foot-note">Projeto acadêmico · dados fictícios · Aeria 2026</p>`,
})
export class AdminLayout {}
