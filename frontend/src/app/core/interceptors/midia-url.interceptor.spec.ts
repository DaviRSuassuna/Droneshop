import { HttpRequest, HttpResponse } from '@angular/common/http';
import { firstValueFrom, of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { environment } from '../../../environments/environment';
import { absolutizarMidias, midiaUrlInterceptor } from './midia-url.interceptor';

describe('absolutizarMidias', () => {
  const api = 'http://localhost:8080';

  it('prefixa os caminhos de mídia em qualquer nível do JSON', () => {
    const corpo = {
      items: [{ nome: 'Falcon', imagemPrincipal: '/midias/arquivos/a.webp', galeria: ['/midias/arquivos/b.png'] }],
    };
    expect(absolutizarMidias(corpo, api)).toEqual({
      items: [
        {
          nome: 'Falcon',
          imagemPrincipal: 'http://localhost:8080/midias/arquivos/a.webp',
          galeria: ['http://localhost:8080/midias/arquivos/b.png'],
        },
      ],
    });
  });

  it('não mexe em URL externa, texto comum nem valores nulos', () => {
    const corpo = { url: 'https://youtu.be/x', descricao: 'ver /midias/arquivos/', logo: null, n: 3 };
    expect(absolutizarMidias(corpo, api)).toEqual(corpo);
  });
});

describe('midiaUrlInterceptor', () => {
  it('devolve resposta binária intacta (PDF da etiqueta e da NF-e)', async () => {
    const pdf = new Blob(['%PDF'], { type: 'application/pdf' });
    const requisicao = new HttpRequest('GET', `${environment.apiUrl}/notas-fiscais/1/danfe`, {
      responseType: 'blob',
    });
    const evento = await firstValueFrom(
      midiaUrlInterceptor(requisicao, () => of(new HttpResponse({ body: pdf }))),
    );
    expect((evento as HttpResponse<Blob>).body).toBe(pdf);
  });
});
