import { Component, ElementRef, contentChild, signal } from '@angular/core';

@Component({
  selector: 'app-senha-visivel',
  template: `
    <ng-content select="input" />
    <button
      type="button"
      [attr.aria-label]="visivel() ? 'Ocultar senha' : 'Mostrar senha'"
      [attr.aria-pressed]="visivel()"
      (mousedown)="$event.preventDefault()"
      (click)="alternar()"
    >
      <svg class="ico" viewBox="0 0 24 24" stroke="currentColor" aria-hidden="true">
        @if (visivel()) {
          <path d="M3 3 21 21M10.6 10.6a2 2 0 0 0 2.8 2.8" />
          <path
            d="M9.5 5.3A10 10 0 0 1 12 5c6.5 0 10 7 10 7a15 15 0 0 1-2.4 3.2M6.2 6.2A18 18 0 0 0 2 12s3.5 7 10 7a10 10 0 0 0 5.8-1.8"
          />
        } @else {
          <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" />
          <circle cx="12" cy="12" r="3" />
        }
      </svg>
    </button>
  `,
  styleUrl: './senha-visivel.scss',
})
export class SenhaVisivel {
  private readonly campo = contentChild.required<ElementRef<HTMLInputElement>>('campoSenha');
  protected readonly visivel = signal(false);

  protected alternar(): void {
    const input = this.campo().nativeElement;
    const { selectionStart, selectionEnd, selectionDirection } = input;
    const visivel = !this.visivel();
    input.type = visivel ? 'text' : 'password';
    this.visivel.set(visivel);
    input.focus({ preventScroll: true });
    input.setSelectionRange(selectionStart, selectionEnd, selectionDirection ?? 'none');
  }

  ocultar(): void {
    if (this.visivel()) {
      this.campo().nativeElement.type = 'password';
      this.visivel.set(false);
    }
  }
}
