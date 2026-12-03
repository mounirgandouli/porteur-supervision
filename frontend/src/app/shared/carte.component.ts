import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  ViewChild,
  effect,
  input,
  output,
} from '@angular/core';
import * as L from 'leaflet';

/** Un point à afficher : la page qui utilise la carte choisit sa couleur et son infobulle. */
export interface PointCarte {
  code: string;
  latitude: number;
  longitude: number;
  couleur: string;
  infobulle: string;
  /** Point estompé (ex. Porteur retiré). */
  attenue?: boolean;
}

export interface Position {
  latitude: number;
  longitude: number;
}

/** Emprise de la Tunisie : vue initiale tant qu'aucun point n'est connu. */
const LIMITES_TUNISIE = L.latLngBounds([30.2, 7.5], [37.6, 11.6]);
/** Zoom maximal du cadrage automatique, pour garder la Tunisie entière à l'écran. */
const ZOOM_MAX_CADRAGE = 9;
/** Limite de déplacement : la Tunisie avec une marge (la carte ne peut plus partir vers l'Europe). */
export const LIMITES_DEPLACEMENT = L.latLngBounds([29.4, 6.6], [38.4, 12.4]);
/** Zoom minimal absolu ; le zoom minimal réel dépend de la taille du panneau (voir reglagesPour). */
export const ZOOM_MIN = 6;

/**
 * Limites et zoom minimum à appliquer pour la taille actuelle du panneau, sans bande grise.
 * Avec des limites fixes, un panneau plus large qu'elles au zoom minimum fait centrer les limites par Leaflet et laisse du
 * gris de chaque côté (les limites ne couvrent que ~260 px à zoom 6). On élargit donc les limites juste assez pour que la
 * vue qui montre la Tunisie entière y tienne, puis le zoom minimum est celui pour lequel la vue tient dans ces limites :
 * la Tunisie entière reste affichable et l'on ne peut jamais voir hors de la zone couverte.
 */
export function reglagesPour(carte: L.Map): { limites: L.LatLngBounds; zoomMin: number } {
  const zoomTunisie = carte.getBoundsZoom(LIMITES_TUNISIE);
  if (!Number.isFinite(zoomTunisie) || zoomTunisie <= 0) {
    return { limites: LIMITES_DEPLACEMENT, zoomMin: ZOOM_MIN };   // conteneur sans taille (tests, onglet masqué)
  }
  // Vue qui montre la Tunisie entière, centrée sur elle, à ce zoom : moitié de la taille du panneau de chaque côté.
  const taille = carte.getSize();
  const centre = carte.project(LIMITES_TUNISIE.getCenter(), zoomTunisie);
  const vue = L.latLngBounds(
    carte.unproject(L.point(centre.x - taille.x / 2, centre.y + taille.y / 2), zoomTunisie),
    carte.unproject(L.point(centre.x + taille.x / 2, centre.y - taille.y / 2), zoomTunisie));
  const limites = L.latLngBounds(LIMITES_DEPLACEMENT.getSouthWest(), LIMITES_DEPLACEMENT.getNorthEast()).extend(vue);
  const dedans = carte.getBoundsZoom(limites, true);
  return { limites, zoomMin: Number.isFinite(dedans) ? Math.max(ZOOM_MIN, dedans) : ZOOM_MIN };
}

/**
 * Carte Leaflet : un point coloré par Porteur.
 * En mode choixPosition, un clic sur la carte émet la position cliquée (formulaires du parc).
 */
@Component({
  selector: 'app-carte',
  standalone: true,
  template: `<div #conteneur class="carte" [class.choix]="choixPosition()"></div>`,
  styles: [`
    :host { display: block; height: 100%; }
    .carte { height: 100%; min-height: 420px; border-radius: 10px; }
    .carte.choix { cursor: crosshair; }
  `],
})
export class CarteComponent implements AfterViewInit, OnDestroy {
  readonly points = input.required<PointCarte[]>();
  readonly selection = input<string | null>(null);
  readonly choixPosition = input(false);
  readonly positionChoisie = input<Position | null>(null);
  readonly selectionner = output<string>();
  readonly positionCliquee = output<Position>();

  @ViewChild('conteneur', { static: true }) private conteneur!: ElementRef<HTMLDivElement>;

  private carte?: L.Map;
  private readonly marqueurs = new Map<string, L.CircleMarker>();
  private reperePosition?: L.CircleMarker;
  private cadrageFait = false;
  private observateurTaille?: ResizeObserver;

  constructor() {
    effect(() => {
      // Les signaux sont lus avant le test pour que l'effet se relance à chaque changement.
      const points = this.points();
      const selection = this.selection();
      const position = this.positionChoisie();
      if (this.carte) {
        this.dessiner(points, selection);
        this.dessinerPosition(position);
      }
    });
  }

  ngAfterViewInit(): void {
    this.carte = L.map(this.conteneur.nativeElement, {
      zoomControl: true,
      maxBounds: LIMITES_DEPLACEMENT,   // recalculées à la taille du panneau par ajusterZoomMinimum
      maxBoundsViscosity: 1,
      minZoom: ZOOM_MIN,
    });
    // La grille CSS peut donner sa taille finale au conteneur après la création de la carte :
    // Leaflet garde alors l'ancienne taille et le cadrage tombe à côté (Espagne, Libye…).
    this.carte.invalidateSize();
    this.ajusterZoomMinimum();
    this.carte.fitBounds(LIMITES_TUNISIE, { maxZoom: ZOOM_MAX_CADRAGE });
    this.observateurTaille = new ResizeObserver(() => {
      this.carte?.invalidateSize();
      this.ajusterZoomMinimum();
    });
    this.observateurTaille.observe(this.conteneur.nativeElement);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 18,
      minZoom: ZOOM_MIN,
      // Pas de « bounds » sur la couche : la vue est déjà contenue dans LIMITES_DEPLACEMENT par le zoom minimum
      // (ajusterZoomMinimum) ; restreindre les tuiles laissait des bandes grises de chaque côté.
      attribution: '&copy; contributeurs OpenStreetMap',
    }).addTo(this.carte);
    this.carte.on('click', (e: L.LeafletMouseEvent) => {
      if (this.choixPosition()) {
        this.positionCliquee.emit({ latitude: arrondir(e.latlng.lat), longitude: arrondir(e.latlng.lng) });
      }
    });
    this.dessiner(this.points(), this.selection());
    this.dessinerPosition(this.positionChoisie());
  }

  /** Recalculé à chaque changement de taille du panneau : voir reglagesPour. */
  private ajusterZoomMinimum(): void {
    const carte = this.carte;
    if (!carte) {
      return;
    }
    const { limites, zoomMin } = reglagesPour(carte);
    carte.setMaxBounds(limites);
    carte.setMinZoom(zoomMin);
    if (carte.getZoom() < zoomMin) {
      carte.setZoom(zoomMin);
    }
  }

  ngOnDestroy(): void {
    this.observateurTaille?.disconnect();
    this.carte?.remove();
  }

  private dessiner(points: PointCarte[], selection: string | null): void {
    const carte = this.carte;
    if (!carte) {
      return;
    }
    const presents = new Set<string>();

    for (const p of points) {
      presents.add(p.code);
      const selectionne = p.code === selection;
      const style: L.CircleMarkerOptions = {
        radius: selectionne ? 12 : 8,
        color: selectionne ? '#f5a524' : '#ffffff',
        weight: selectionne ? 3 : 2,
        fillColor: p.couleur,
        fillOpacity: p.attenue ? 0.4 : 0.95,
        // Un clic sur un point ne doit pas aussi être compris comme un choix de position.
        bubblingMouseEvents: false,
      };

      const existant = this.marqueurs.get(p.code);
      if (existant) {
        existant.setLatLng([p.latitude, p.longitude]);
        existant.setStyle(style);
        existant.setTooltipContent(p.infobulle);
        if (selectionne) {
          existant.bringToFront();
        }
      } else {
        const marqueur = L.circleMarker([p.latitude, p.longitude], style)
          .bindTooltip(p.infobulle)
          .on('click', () => this.selectionner.emit(p.code))
          .addTo(carte);
        this.marqueurs.set(p.code, marqueur);
      }
    }

    for (const [code, marqueur] of this.marqueurs) {
      if (!presents.has(code)) {
        marqueur.remove();
        this.marqueurs.delete(code);
      }
    }

    if (!this.cadrageFait && points.length > 0) {
      const limites = L.latLngBounds(points.map((p) => [p.latitude, p.longitude] as L.LatLngTuple));
      carte.invalidateSize();
      carte.fitBounds(limites, { padding: [30, 30], maxZoom: ZOOM_MAX_CADRAGE });
      this.cadrageFait = true;
    }
  }

  /** Repère en pointillés de la position en cours de saisie. */
  private dessinerPosition(position: Position | null): void {
    const carte = this.carte;
    if (!carte) {
      return;
    }
    if (!position) {
      this.reperePosition?.remove();
      this.reperePosition = undefined;
      return;
    }
    const latLng: L.LatLngTuple = [position.latitude, position.longitude];
    if (this.reperePosition) {
      this.reperePosition.setLatLng(latLng);
    } else {
      this.reperePosition = L.circleMarker(latLng, {
        radius: 11,
        color: '#60a5fa',
        weight: 3,
        dashArray: '4 4',
        fillColor: '#60a5fa',
        fillOpacity: 0.25,
        interactive: false,
      }).addTo(carte);
    }
  }
}

/** 6 décimales ≈ 10 cm : largement assez pour placer un Porteur. */
function arrondir(valeur: number): number {
  return Math.round(valeur * 1e6) / 1e6;
}
