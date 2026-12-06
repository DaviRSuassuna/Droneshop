import { Injectable, signal } from '@angular/core';

/**
 * Aviso curto no rodapé da tela (protótipo: spell.js, .sp-toast do Pop Button):
 * "Falcon X2 Pro adicionado à sacola". Some sozinho; um aviso novo substitui o anterior.
 */
@Injectable({ providedIn: 'root' })
export class AvisoService {
  /** Último texto; continua na tela enquanto o aviso some, para não piscar vazio. */
  readonly mensagem = signal('');
  readonly visivel = signal(false);
  private timer: ReturnType<typeof setTimeout> | undefined;

  mostrar(texto: string, duracaoMs = 1800): void {
    clearTimeout(this.timer);
    this.mensagem.set(texto);
    this.visivel.set(true);
    this.timer = setTimeout(() => this.visivel.set(false), duracaoMs);
  }
}
