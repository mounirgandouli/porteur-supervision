import { Injectable, computed, signal } from '@angular/core';
import Keycloak from 'keycloak-js';
import { LIBELLES_ROLE, Permissions, ROLES, Role, permissions, rolePrincipal } from './permissions';

/** Keycloak est publié sur le port 8180 de la même machine que le frontend. */
const KEYCLOAK_URL = `${location.protocol}//${location.hostname}:8180`;
const REALM = 'tukhnanutha';
const CLIENT_ID = 'supervision-frontend';
/** Un jeton est renouvelé s'il lui reste moins de 30 s : jamais de requête avec un jeton sur le point d'expirer. */
const MARGE_RENOUVELLEMENT_S = 30;

export interface Utilisateur {
  /** Identifiant Keycloak (claim « sub ») : sert à reconnaître son propre compte. */
  id: string;
  login: string;
  nom: string;
  roles: Role[];
  filiale: string | null;
}

/**
 * Connexion OIDC à Keycloak (flux « authorization code » avec PKCE, client public) et état de l'utilisateur.
 * Aucun mot de passe ne passe par l'application : la saisie se fait sur la page de Keycloak.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private keycloak?: Keycloak;

  readonly utilisateur = signal<Utilisateur | null>(null);
  readonly permissions = computed<Permissions>(() => permissions(this.utilisateur()?.roles ?? [], this.utilisateur()?.filiale ?? null));
  readonly libelleRole = computed(() => {
    const role = rolePrincipal(this.utilisateur()?.roles ?? []);
    return role ? LIBELLES_ROLE[role] : 'Aucun rôle';
  });

  /** Appelé au démarrage de l'application : redirige vers la page de connexion si besoin. */
  async demarrer(): Promise<void> {
    this.keycloak = new Keycloak({ url: KEYCLOAK_URL, realm: REALM, clientId: CLIENT_ID });
    await this.keycloak.init({ onLoad: 'login-required', pkceMethod: 'S256', checkLoginIframe: false });
    this.lireUtilisateur();
    this.keycloak.onAuthRefreshSuccess = () => this.lireUtilisateur();
  }

  /** Jeton d'accès valide (renouvelé au besoin) ; renvoie vers la connexion si la session a expiré. */
  async jetonValide(): Promise<string> {
    const keycloak = this.keycloak;
    if (!keycloak) {
      throw new Error('Authentification non démarrée');
    }
    try {
      await keycloak.updateToken(MARGE_RENOUVELLEMENT_S);
    } catch {
      await keycloak.login();
    }
    return keycloak.token!;
  }

  deconnecter(): void {
    void this.keycloak?.logout({ redirectUri: location.origin });
  }

  private lireUtilisateur(): void {
    const jeton = this.keycloak?.tokenParsed as
      | { sub?: string; preferred_username?: string; name?: string; filiale?: string; realm_access?: { roles?: string[] } }
      | undefined;
    if (!jeton) {
      this.utilisateur.set(null);
      return;
    }
    const roles = (jeton.realm_access?.roles ?? []).filter((r): r is Role => (ROLES as string[]).includes(r));
    this.utilisateur.set({
      id: jeton.sub ?? '',
      login: jeton.preferred_username ?? '?',
      nom: jeton.name ?? jeton.preferred_username ?? '?',
      roles,
      filiale: jeton.filiale ?? null,
    });
  }
}
