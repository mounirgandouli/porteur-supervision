import { APP_INITIALIZER, ApplicationConfig, LOCALE_ID, inject, provideZoneChangeDetection } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withInMemoryScrolling } from '@angular/router';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { routes } from './app.routes';
import { AuthService } from './core/auth/auth.service';
import { jetonInterceptor } from './core/interceptors/jeton.interceptor';

registerLocaleData(localeFr);

export const appConfig: ApplicationConfig = {
  providers: [
    provideZoneChangeDetection({ eventCoalescing: true }),
    // Connexion Keycloak avant tout affichage (redirection vers la page de connexion si besoin).
    {
      provide: APP_INITIALIZER,
      multi: true,
      useFactory: () => {
        const auth = inject(AuthService);
        return () => auth.demarrer();
      },
    },
    provideHttpClient(withInterceptors([jetonInterceptor])),
    // anchorScrolling : le compteur d'alertes de l'en-tête descend jusqu'au panneau (#alertes)
    provideRouter(routes, withInMemoryScrolling({ anchorScrolling: 'enabled' })),
    { provide: LOCALE_ID, useValue: 'fr' },
  ],
};
