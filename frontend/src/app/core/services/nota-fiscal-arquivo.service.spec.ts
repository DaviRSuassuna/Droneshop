import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../../environments/environment';
import { NotaFiscalArquivoService } from './nota-fiscal-arquivo.service';

describe('NotaFiscalArquivoService', () => {
  it.each(['danfe', 'xml'])('baixa %s pelo caminho devolvido na nota', (arquivo) => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const caminho = `/notas-fiscais/3/${arquivo}`;

    TestBed.inject(NotaFiscalArquivoService).arquivo(caminho).subscribe();

    const req = http.expectOne(`${environment.apiUrl}${caminho}`);
    expect(req.request.method).toBe('GET');
    expect(req.request.body).toBeNull();
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob());
    http.verify();
  });
});
