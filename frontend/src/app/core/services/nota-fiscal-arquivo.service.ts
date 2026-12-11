import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

@Injectable({ providedIn: 'root' })
export class NotaFiscalArquivoService {
  private readonly http = inject(HttpClient);

  arquivo(caminho: string): Observable<Blob> {
    return this.http.get(`${environment.apiUrl}${caminho}`, { responseType: 'blob' });
  }
}
