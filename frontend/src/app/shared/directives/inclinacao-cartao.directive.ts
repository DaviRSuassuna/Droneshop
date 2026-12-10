import { Directive, ElementRef, inject } from '@angular/core';

@Directive({
  selector: '[appInclinacaoCartao]',
  host: {
    class: 'cartao-inclinavel',
    '(pointerdown)': 'inclinar($event)',
    '(pointermove)': 'acompanhar($event)',
    '(pointerleave)': 'restaurar()',
    '(pointerup)': 'soltar($event)',
    '(pointercancel)': 'restaurar()',
  },
})
export class InclinacaoCartaoDirective {
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  acompanhar(evento: PointerEvent): void {
    if (evento.pointerType === 'mouse' || this.elemento.classList.contains('inclinado')) {
      this.inclinar(evento);
    }
  }

  inclinar(evento: PointerEvent): void {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

    const { left, top, width, height } = this.elemento.getBoundingClientRect();
    const x = Math.min(1, Math.max(0, (evento.clientX - left) / width));
    const y = Math.min(1, Math.max(0, (evento.clientY - top) / height));
    const limite = evento.pointerType === 'mouse' ? 10 : 12;
    this.elemento.style.setProperty('--cartao-rx', `${(0.5 - y) * 2 * limite}deg`);
    this.elemento.style.setProperty('--cartao-ry', `${(x - 0.5) * 2 * limite}deg`);
    this.elemento.style.setProperty('--cartao-x', `${x * 100}%`);
    this.elemento.style.setProperty('--cartao-y', `${y * 100}%`);
    this.elemento.classList.add('inclinado');
  }

  soltar(evento: PointerEvent): void {
    if (evento.pointerType !== 'mouse') this.restaurar();
  }

  restaurar(): void {
    this.elemento.classList.remove('inclinado');
  }
}
