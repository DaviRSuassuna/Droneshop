import { TestBed } from '@angular/core/testing';
import { environment } from '../../../environments/environment';
import { CreditosImagens } from './creditos-imagens';

describe('CreditosImagens', () => {
  it('mostra os créditos das 11 fotos dos seis drones DJI', () => {
    const fixture = TestBed.createComponent(CreditosImagens);
    fixture.detectChanges();
    const pagina = fixture.nativeElement as HTMLElement;
    const creditos = Array.from(pagina.querySelectorAll('li'));

    expect(pagina.querySelector('h1')?.textContent).toBe('Créditos das imagens');
    expect(creditos.map((credito) => credito.querySelector('h2')?.textContent)).toEqual([
      ...Array(4).fill('DJI Mini 4 Pro'),
      ...Array(2).fill('DJI Mavic Air 2'),
      ...Array(2).fill('DJI Mavic 2 Pro'),
      'DJI Phantom 3 Advanced',
      'DJI Phantom 3 Standard',
      'DJI Phantom 2 Vision+',
    ]);
    const miniaturas = creditos.map((credito) => credito.querySelector('img')?.getAttribute('src'));
    expect(miniaturas.every(Boolean)).toBe(true);
    expect(new Set(miniaturas).size).toBe(11);

    const primeiro = creditos[0];
    expect(primeiro.querySelector('p')?.textContent).toBe('Jacek Halicki');
    expect(primeiro.querySelector('img')?.getAttribute('src')).toBe(
      `${environment.apiUrl.replace(/\/$/, '')}/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d24.webp`,
    );
    expect(primeiro.querySelector('a')?.textContent).toBe('CC BY-SA 4.0');
    expect(primeiro.querySelector('a')?.getAttribute('href')).toBe(
      'https://creativecommons.org/licenses/by-sa/4.0/',
    );
    expect(primeiro.querySelector('a:last-child')?.getAttribute('href')).toBe(
      'https://commons.wikimedia.org/wiki/File:2024_Dron_DJI_Mini_4_Pro_(01).jpg',
    );

    const padrao = creditos[9];
    expect(padrao.querySelector('p')?.textContent).toBe('Clemenspool');
    expect(padrao.querySelector('a')?.textContent).toBe('CC0');
    expect(padrao.querySelector('a')?.getAttribute('href')).toBe(
      'https://creativecommons.org/publicdomain/zero/1.0/',
    );
    expect(padrao.querySelector('a:last-child')?.getAttribute('href')).toBe(
      'https://commons.wikimedia.org/wiki/File:DJI_Phantom_3_Standard.jpg',
    );
  });
});
