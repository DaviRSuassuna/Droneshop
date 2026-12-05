import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

/** Anexo já enviado: o id vai em idsAnexos da avaliação ou do chamado. */
export interface AnexoEnviado {
  id: number;
  nome: string;
  url: string;
  contentType: string;
  tamanho: number;
}

/** Anexo exibido na avaliação ou na mensagem do chamado. */
export interface Anexo {
  nome: string;
  url: string;
  contentType: string;
}

/** Fotos e vídeo do cliente para avaliações e chamados (até 50 MB, até 5 por envio). */
@Injectable({ providedIn: 'root' })
export class AnexoService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiUrl;

  enviar(arquivo: File): Observable<AnexoEnviado> {
    const corpo = new FormData();
    corpo.append('arquivo', arquivo, arquivo.name);
    return this.http.post<AnexoEnviado>(`${this.api}/conta/anexos`, corpo);
  }
}
