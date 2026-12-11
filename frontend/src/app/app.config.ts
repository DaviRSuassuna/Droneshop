import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { TitleStrategy, provideRouter } from '@angular/router';
import { catchError, of } from 'rxjs';
import { AuthService } from './core/services/auth.service';
import { routes } from './app.routes';
import { authInterceptor } from './core/interceptors/auth.interceptor';
import { midiaUrlInterceptor } from './core/interceptors/midia-url.interceptor';
import { TituloPadraoStrategy } from './core/utils/titulo-padrao.strategy';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideAppInitializer(() =>
      inject(AuthService)
        .renovar()
        .pipe(catchError(() => of(null))),
    ),
    provideRouter(routes),
    { provide: TitleStrategy, useClass: TituloPadraoStrategy },
    provideHttpClient(withInterceptors([authInterceptor, midiaUrlInterceptor])),
  ],
};
