import { Component, ElementRef, effect, inject, viewChild } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AvisoService } from '../../core/services/aviso.service';
import { FaixaPromocao } from './faixa-promocao/faixa-promocao';
import { StorefrontFooter } from './storefront-footer/storefront-footer';
import { StorefrontNav } from './storefront-nav/storefront-nav';

// Casca da loja (protótipo 02): faixa de promoção, menu, conteúdo de cada rota e rodapé.
@Component({
  selector: 'app-storefront-layout',
  imports: [FaixaPromocao, StorefrontNav, StorefrontFooter, RouterOutlet],
  template: `
    <app-faixa-promocao />
    <app-storefront-nav />
    <router-outlet />
    <app-storefront-footer />
    <div #toast class="sp-toast" popover="manual" [class.erro]="aviso.tipo() === 'erro'"
      [class.on]="aviso.visivel()" [attr.aria-hidden]="!aviso.visivel()"
      [attr.role]="aviso.tipo() === 'erro' ? 'alert' : 'status'">
      {{ aviso.mensagem() }}
    </div>
  `,
})
export class StorefrontLayout {
  protected readonly aviso = inject(AvisoService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly toast = viewChild<ElementRef<HTMLElement>>('toast');

  constructor() {
    effect(() => {
      const visivel = this.aviso.visivel() && !!this.aviso.mensagem();
      const toast = this.toast()?.nativeElement;
      if (!toast) return;

      if (visivel) {
        const host = this.host.nativeElement;
        // Durante um modal, a região de aviso precisa ficar dentro dele para ser anunciada.
        const destino = host.querySelector('dialog:modal') ?? host;
        if (toast.parentElement !== destino) destino.append(toast);
      }
      toast.togglePopover?.(visivel);
    });
  }
}
