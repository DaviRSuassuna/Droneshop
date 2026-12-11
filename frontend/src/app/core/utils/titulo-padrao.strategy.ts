import { Injectable, inject } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

export const TITULO_PADRAO = 'Aeria Drones';

/** Rota sem título volta ao padrão, para não herdar o da página anterior. */
@Injectable({ providedIn: 'root' })
export class TituloPadraoStrategy extends TitleStrategy {
  private readonly titulo = inject(Title);

  override updateTitle(estado: RouterStateSnapshot): void {
    this.titulo.setTitle(this.buildTitle(estado) ?? TITULO_PADRAO);
  }
}
