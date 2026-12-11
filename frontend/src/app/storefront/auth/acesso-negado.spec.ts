import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { Papel } from '../../core/models/auth.model';
import { AuthService } from '../../core/services/auth.service';
import { AcessoNegado } from './acesso-negado';

@Component({ template: '' })
class Vazia {}

function montar(papel: Papel | null, email = 'conta@exemplo.com') {
  const auth = {
    autenticado: () => papel !== null,
    eu: vi.fn(() => of({ id: 1, nome: 'Conta de exemplo', email, papeis: [papel] })),
    temPapel: (consultado: Papel) =>
      consultado === papel || (consultado === 'ADMINISTRATIVO' && papel === 'ADMIN'),
    sair: vi.fn((): Observable<void> => of(undefined)),
  };
  TestBed.configureTestingModule({
    imports: [AcessoNegado],
    providers: [
      provideRouter([{ path: 'entrar', component: Vazia }]),
      { provide: AuthService, useValue: auth },
    ],
  });
  const fixture = TestBed.createComponent(AcessoNegado);
  fixture.detectChanges();
  return { auth, fixture, el: fixture.nativeElement as HTMLElement, router: TestBed.inject(Router) };
}

describe('AcessoNegado', () => {
  it('identifica a conta autenticada pelo e-mail', () => {
    const { el } = montar('ADMINISTRATIVO');
    expect(el.textContent).toContain('Você entrou como conta@exemplo.com');
    expect(el.querySelector('a[href="/"]')?.textContent).toBe('Voltar para a loja');
  });

  it('identifica a conta pelo nome quando o e-mail está vazio', () => {
    const { el } = montar('CLIENTE', '');
    expect(el.textContent).toContain('Você entrou como Conta de exemplo');
  });

  it('omite a identificação quando não há sessão', () => {
    const { auth, el } = montar(null);
    expect(auth.eu).not.toHaveBeenCalled();
    expect(el.textContent).not.toContain('Você entrou como');
  });

  it.each([
    { papel: 'ADMINISTRATIVO', exibePainel: true },
    { papel: 'ADMIN', exibePainel: true },
    { papel: 'CLIENTE', exibePainel: false },
    { papel: null, exibePainel: false },
  ] as const)('exibe o link do painel conforme o papel $papel', ({ papel, exibePainel }) => {
    const { el } = montar(papel);
    const link = el.querySelector('a[href="/admin"]');
    expect(link?.textContent?.trim() ?? null).toBe(exibePainel ? 'Ir para o painel' : null);
  });

  it.each([false, true])('encerra a sessão e navega para /entrar (falha: %s)', async (falha) => {
    const { auth, el, fixture, router } = montar('ADMINISTRATIVO');
    if (falha) auth.sair.mockReturnValue(throwError(() => new Error('Falha no logout')));

    const botao = el.querySelector<HTMLButtonElement>('button.btn.p')!;
    expect(botao.textContent?.trim()).toBe('Sair e entrar com outra conta');
    botao.click();
    expect(auth.sair).toHaveBeenCalledOnce();

    await fixture.whenStable();
    expect(router.url).toBe('/entrar');
  });
});
