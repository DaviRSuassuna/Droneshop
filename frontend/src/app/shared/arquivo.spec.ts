import { imprimirPdf } from './arquivo';

describe('imprimirPdf', () => {
  const createObjectURL = vi.fn();
  const revokeObjectURL = vi.fn();
  const blob = new Blob(['%PDF'], { type: 'application/pdf' });

  beforeEach(() => {
    createObjectURL.mockReset().mockReturnValueOnce('blob:impressao').mockReturnValueOnce('blob:download');
    revokeObjectURL.mockReset();
    vi.stubGlobal('URL', Object.assign(class extends URL {}, { createObjectURL, revokeObjectURL }));
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.runOnlyPendingTimers();
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  function abrirIframe(print: () => void) {
    imprimirPdf('etiqueta.pdf', blob);
    const iframe = document.querySelector<HTMLIFrameElement>('iframe[src="blob:impressao"]')!;
    const janela = Object.assign(new EventTarget(), { print });
    Object.defineProperty(iframe, 'contentWindow', { value: janela });
    return { iframe, janela };
  }

  it('imprime no carregamento e libera o PDF ao terminar', () => {
    const print = vi.fn();
    const { iframe, janela } = abrirIframe(print);
    expect(print).not.toHaveBeenCalled();
    iframe.dispatchEvent(new Event('load'));

    expect(print).toHaveBeenCalledOnce();
    expect(iframe.isConnected).toBe(true);
    expect(revokeObjectURL).not.toHaveBeenCalled();
    janela.dispatchEvent(new Event('afterprint'));
    expect(iframe.isConnected).toBe(false);
    expect(revokeObjectURL).toHaveBeenCalledExactlyOnceWith('blob:impressao');
  });

  it('baixa o mesmo PDF se o iframe não puder imprimir', () => {
    const downloads: string[] = [];
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      downloads.push(this.download);
    });
    const { iframe } = abrirIframe(() => {
      throw new Error('Impressão indisponível');
    });
    iframe.dispatchEvent(new Event('load'));
    vi.runOnlyPendingTimers();

    expect(downloads).toEqual(['etiqueta.pdf']);
    expect(createObjectURL.mock.calls).toEqual([[blob], [blob]]);
    expect(iframe.isConnected).toBe(false);
    expect(revokeObjectURL.mock.calls).toEqual([['blob:impressao'], ['blob:download']]);
  });
});
