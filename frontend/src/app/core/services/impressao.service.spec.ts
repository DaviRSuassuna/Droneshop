import { TestBed } from '@angular/core/testing';
import { ImpressaoService } from './impressao.service';

describe('ImpressaoService', () => {
  afterEach(() => {
    document.querySelectorAll('iframe').forEach((iframe) => iframe.remove());
    vi.unstubAllGlobals();
  });

  it('abre o PDF num iframe oculto para imprimir', () => {
    vi.stubGlobal('URL', Object.assign(class extends URL {}, { createObjectURL: () => 'blob:pdf', revokeObjectURL: vi.fn() }));
    vi.spyOn(HTMLIFrameElement.prototype, 'src', 'set').mockImplementation(function (this: HTMLIFrameElement, valor: string) {
      this.setAttribute('data-src', valor);
    });

    TestBed.inject(ImpressaoService).imprimirPdf('etiqueta.pdf', new Blob(['%PDF'], { type: 'application/pdf' }));

    const iframe = document.querySelector('iframe[data-src="blob:pdf"]');
    expect(iframe?.getAttribute('aria-hidden')).toBe('true');
  });
});
