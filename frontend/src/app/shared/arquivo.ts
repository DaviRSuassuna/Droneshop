import { HttpErrorResponse } from '@angular/common/http';

/** Baixa a resposta binária da API usando o navegador. */
export function baixarArquivo(arquivo: string, blob: Blob): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = arquivo;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}

export function abrirArquivo(blob: Blob): void {
  const url = URL.createObjectURL(blob);
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

export function imprimirPdf(arquivo: string, blob: Blob): void {
  if (navigator.pdfViewerEnabled === false) {
    baixarArquivo(arquivo, blob);
    return;
  }

  const url = URL.createObjectURL(blob);
  const iframe = document.createElement('iframe');
  iframe.setAttribute('aria-hidden', 'true');
  iframe.tabIndex = -1;
  iframe.style.cssText = 'position:fixed;width:1px;height:1px;border:0;opacity:0;pointer-events:none';

  let prazo: ReturnType<typeof setTimeout>;
  let encerrado = false;
  const limpar = () => {
    if (encerrado) return;
    encerrado = true;
    clearTimeout(prazo);
    iframe.remove();
    URL.revokeObjectURL(url);
  };
  const baixar = () => {
    if (encerrado) return;
    limpar();
    baixarArquivo(arquivo, blob);
  };

  iframe.addEventListener('error', baixar, { once: true });
  iframe.addEventListener(
    'load',
    () => {
      if (encerrado) return;
      clearTimeout(prazo);
      try {
        const janela = iframe.contentWindow;
        if (!janela || typeof janela.print !== 'function') {
          baixar();
          return;
        }
        prazo = setTimeout(limpar, 60_000);
        janela.addEventListener('afterprint', limpar, { once: true });
        janela.print();
      } catch {
        baixar();
      }
    },
    { once: true },
  );
  iframe.src = url;
  prazo = setTimeout(baixar, 10_000);
  document.body.append(iframe);
}

export async function detalheErroArquivo(erro: HttpErrorResponse, padrao: string): Promise<string> {
  try {
    const corpo = erro.error instanceof Blob ? JSON.parse(await erro.error.text()) : erro.error;
    return corpo?.detail ?? padrao;
  } catch {
    return padrao;
  }
}
