import { Router } from '@angular/router';
import { catchError, of } from 'rxjs';
import { AuthService } from '../services/auth.service';

export function sairParaEntrar(auth: AuthService, router: Router): void {
  const logout = auth.autenticado() ? auth.sair() : of<void>(undefined);
  logout.pipe(catchError(() => of(undefined))).subscribe(() => {
    void router.navigateByUrl('/entrar');
  });
}
