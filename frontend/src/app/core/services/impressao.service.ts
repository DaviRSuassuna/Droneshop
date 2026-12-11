import { Injectable } from '@angular/core';
import { imprimirPdf } from '../../shared/arquivo';

/** Ponto de injeção da impressão de PDF, para as telas trocarem por um falso nos testes. */
@Injectable({ providedIn: 'root' })
export class ImpressaoService {
  imprimirPdf(arquivo: string, blob: Blob): void {
    imprimirPdf(arquivo, blob);
  }
}
