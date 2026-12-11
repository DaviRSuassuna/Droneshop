import { Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { AuthService } from '../../core/services/auth.service';
import { ContaLayout } from './conta-layout';
import { ContaSessao } from './conta-sessao';

@Component({
  template: `<button id="renomear" type="button" (click)="sessao.renomear('Nome atualizado')">
    Renomear
  </button>`,
})
class Perfil {
  protected readonly sessao = inject(ContaSessao);
}

@Component({ template: '<h1>Meus pedidos</h1>' })
class Pedidos {}

describe('ContaLayout', () => {
  it('carrega o perfil uma vez e mantém o menu ao trocar de seção', async () => {
    const eu = vi.fn(() => of({ nome: 'Cliente Teste', email: 'cliente@example.com' }));
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: { eu } },
        provideRouter([
          {
            path: 'conta',
            component: ContaLayout,
            children: [
              { path: 'perfil', component: Perfil },
              { path: 'pedidos', component: Pedidos },
            ],
          },
        ]),
      ],
    });

    const tela = await RouterTestingHarness.create('/conta/perfil');
    const menu = tela.routeNativeElement!.querySelector('app-account-menu')!;
    expect(menu.textContent).toContain('Cliente Teste');
    tela.routeNativeElement!.querySelector<HTMLButtonElement>('#renomear')!.click();
    tela.detectChanges();
    expect(menu.textContent).toContain('Nome atualizado');

    await tela.navigateByUrl('/conta/pedidos', ContaLayout);
    expect(tela.routeNativeElement!.querySelector('h1')?.textContent).toBe('Meus pedidos');
    expect(tela.routeNativeElement!.querySelector('app-account-menu')).toBe(menu);
    expect(menu.textContent).toContain('Nome atualizado');
    expect(eu).toHaveBeenCalledTimes(1);
  });
});
