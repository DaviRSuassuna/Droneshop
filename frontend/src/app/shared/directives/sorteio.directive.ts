import { DOCUMENT, DestroyRef, Directive, ElementRef, afterNextRender, inject } from '@angular/core';

const DIGITOS = '0123456789';

/**
 * 11. Randomized Text (protótipo: spell.js): os números da ficha rápida "sorteiam" até o valor
 * quando aparecem na tela. Mexe só no primeiro texto do elemento: em <strong>43<span>min</span>
 * </strong> sorteia o 43 e deixa a unidade como está.
 * Uso: <strong appSorteio>43<span>min</span></strong>.
 */
@Directive({ selector: '[appSorteio]' })
export class SorteioDirective {
  private readonly el = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly doc = inject(DOCUMENT);

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const Observer = this.doc.defaultView?.IntersectionObserver;
      if (!Observer) return;
      let timer: ReturnType<typeof setInterval> | undefined;
      const io = new Observer(
        (entradas) => {
          if (!entradas.some((e) => e.isIntersecting)) return;
          io.disconnect();
          timer = this.sortear();
        },
        { threshold: 0.6 },
      );
      io.observe(this.el.nativeElement);
      destroyRef.onDestroy(() => {
        io.disconnect();
        if (timer) clearInterval(timer);
      });
    });
  }

  private sortear(): ReturnType<typeof setInterval> | undefined {
    const texto = Array.from(this.el.nativeElement.childNodes).find(
      (n) => n.nodeType === Node.TEXT_NODE && n.textContent?.trim(),
    );
    const fim = texto?.textContent ?? '';
    if (!texto || !/\d/.test(fim)) return undefined;
    let k = 0;
    const timer = setInterval(() => {
      k++;
      const fixos = Math.floor(k / 3);
      texto.textContent = [...fim]
        .map((ch, i) => (i < fixos || !/\d/.test(ch) ? ch : DIGITOS[(Math.random() * 10) | 0]))
        .join('');
      if (fixos >= fim.length) {
        clearInterval(timer);
        texto.textContent = fim;
      }
    }, 45);
    return timer;
  }
}
