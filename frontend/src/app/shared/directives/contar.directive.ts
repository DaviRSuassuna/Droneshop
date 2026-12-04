import {
  DOCUMENT,
  DestroyRef,
  Directive,
  ElementRef,
  afterNextRender,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';

/**
 * 16. Números que contam a partir de zero ao aparecer (protótipo: spell.js, faixa de ofertas).
 * A diretiva escreve o texto do elemento: valor + sufixo; sem valor, o texto de vazio.
 * Uso: <b [appContar]="descontoMaximo()" sufixo="%"></b>.
 */
@Directive({ selector: '[appContar]' })
export class ContarDirective {
  readonly appContar = input<number | null | undefined>(null);
  readonly sufixo = input('');
  readonly vazio = input('—');

  private readonly el = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly doc = inject(DOCUMENT);
  private readonly visivel = signal(false);
  private animou = false;
  private quadro = 0;

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const Observer = this.doc.defaultView?.IntersectionObserver;
      if (!Observer) {
        this.visivel.set(true);
        return;
      }
      const io = new Observer(
        (entradas) => {
          if (!entradas.some((e) => e.isIntersecting)) return;
          io.disconnect();
          this.visivel.set(true);
        },
        { threshold: 0.6 },
      );
      io.observe(this.el.nativeElement);
      destroyRef.onDestroy(() => io.disconnect());
    });
    destroyRef.onDestroy(() => cancelAnimationFrame(this.quadro));

    effect(() => {
      const valor = this.appContar();
      const sufixo = this.sufixo();
      const host = this.el.nativeElement;
      cancelAnimationFrame(this.quadro);
      if (valor === null || valor === undefined) {
        host.textContent = this.vazio();
        return;
      }
      // conta uma vez, na primeira vez que aparece com valor; depois só troca o número
      if (!this.visivel() || this.animou) {
        host.textContent = (this.visivel() || this.animou ? valor : 0) + sufixo;
        return;
      }
      this.animou = true;
      const t0 = performance.now();
      const passo = (t: number) => {
        const p = Math.min(1, (t - t0) / 1200);
        host.textContent = Math.round(valor * (1 - Math.pow(1 - p, 3))) + sufixo;
        if (p < 1) this.quadro = requestAnimationFrame(passo);
      };
      this.quadro = requestAnimationFrame(passo);
    });
  }
}
