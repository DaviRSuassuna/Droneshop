import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { environment } from '../../../environments/environment';
import { MercadoPagoSdkService } from './mercado-pago-sdk.service';

describe('MercadoPagoSdkService', () => {
  const seletor = 'script[src="https://sdk.mercadopago.com/js/v2"]';
  let service: MercadoPagoSdkService;

  beforeEach(() => {
    vi.stubGlobal('MercadoPago', undefined);
    TestBed.configureTestingModule({});
    service = TestBed.inject(MercadoPagoSdkService);
  });

  afterEach(() => {
    document.querySelectorAll(seletor).forEach((script) => script.remove());
    vi.unstubAllGlobals();
  });

  it('carrega um único script e inicializa o SDK com a chave pública e o idioma', async () => {
    const primeiraChamada = service.carregar();
    const chamadaSimultanea = service.carregar();
    const scripts = document.querySelectorAll<HTMLScriptElement>(seletor);
    expect(scripts).toHaveLength(1);
    expect(scripts[0].async).toBe(true);

    const sdk = { bricks: vi.fn() };
    const construtor = vi.fn(function () {
      return sdk;
    });
    vi.stubGlobal('MercadoPago', construtor);
    scripts[0].dispatchEvent(new Event('load'));

    await expect(primeiraChamada).resolves.toBe(sdk);
    await expect(chamadaSimultanea).resolves.toBe(sdk);
    await expect(service.carregar()).resolves.toBe(sdk);
    expect(construtor).toHaveBeenCalledExactlyOnceWith(environment.mercadoPagoPublicKey, {
      locale: 'pt-BR',
    });
    expect(document.querySelectorAll(seletor)).toHaveLength(1);
  });

  it('reutiliza o SDK disponível na janela', async () => {
    const sdk = { bricks: vi.fn() };
    vi.stubGlobal('MercadoPago', function () {
      return sdk;
    });

    await expect(service.carregar()).resolves.toBe(sdk);
    expect(document.querySelector(seletor)).toBeNull();
  });

  it('permite tentar novamente após falha no carregamento', async () => {
    const tentativa = service.carregar();
    document.querySelector(seletor)?.dispatchEvent(new Event('error'));

    await expect(tentativa).rejects.toThrow('Não foi possível carregar o SDK do Mercado Pago.');
    expect(document.querySelector(seletor)).toBeNull();

    const novaTentativa = service.carregar();
    const sdk = { bricks: vi.fn() };
    vi.stubGlobal('MercadoPago', function () {
      return sdk;
    });
    document.querySelector(seletor)?.dispatchEvent(new Event('load'));

    await expect(novaTentativa).resolves.toBe(sdk);
  });
});
