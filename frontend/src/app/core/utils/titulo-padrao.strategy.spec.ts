import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router, TitleStrategy, provideRouter } from '@angular/router';
import { TITULO_PADRAO, TituloPadraoStrategy } from './titulo-padrao.strategy';

@Component({ template: '' })
class Pagina {}

describe('TituloPadraoStrategy', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'negado', title: 'Acesso negado | Aeria Drones', component: Pagina },
          { path: 'entrar', component: Pagina },
        ]),
        { provide: TitleStrategy, useClass: TituloPadraoStrategy },
      ],
    });
  });

  it('usa o título da rota e volta ao padrão na rota sem título', async () => {
    const router = TestBed.inject(Router);
    const titulo = TestBed.inject(Title);

    await router.navigateByUrl('/negado');
    expect(titulo.getTitle()).toBe('Acesso negado | Aeria Drones');

    await router.navigateByUrl('/entrar');
    expect(titulo.getTitle()).toBe(TITULO_PADRAO);
  });
});
