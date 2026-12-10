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

export async function detalheErroArquivo(erro: HttpErrorResponse, padrao: string): Promise<string> {
  try {
    const corpo = erro.error instanceof Blob ? JSON.parse(await erro.error.text()) : erro.error;
    return corpo?.detail ?? padrao;
  } catch {
    return padrao;
  }
}
