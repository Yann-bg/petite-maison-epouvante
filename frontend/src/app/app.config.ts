import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { authInterceptor } from 'angular-auth-oidc-client';

import { routes } from './app.routes';
import { fournisseursAuthentification } from './auth/oidc';
import { CONFIGURATION, Configuration } from './configuration/configuration';
import { TitreTraduit } from './shell/titre-traduit';

export function configurationApplication(config: Configuration, origine: string): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      provideRouter(routes, withComponentInputBinding(), withInMemoryScrolling({ scrollPositionRestoration: 'top', anchorScrolling: 'enabled' })),
      provideHttpClient(withFetch(), withInterceptors([authInterceptor()])),
      { provide: TitleStrategy, useExisting: TitreTraduit },
      { provide: CONFIGURATION, useValue: config },
      ...fournisseursAuthentification(config, origine),
    ],
  };
}
