import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../../environments/environment';
import { AnexoService } from './anexo.service';

describe('AnexoService', () => {
  let service: AnexoService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(AnexoService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('envia o arquivo como multipart no campo "arquivo"', () => {
    const arquivo = new File(['x'], 'foto.jpg', { type: 'image/jpeg' });
    service.enviar(arquivo).subscribe();
    const req = http.expectOne(`${environment.apiUrl}/conta/anexos`);
    expect(req.request.method).toBe('POST');
    expect((req.request.body as FormData).get('arquivo')).toBeInstanceOf(File);
    req.flush({ id: 1, nome: 'foto.jpg', url: '/midias/arquivos/a.jpg', contentType: 'image/jpeg', tamanho: 1 });
  });
});
