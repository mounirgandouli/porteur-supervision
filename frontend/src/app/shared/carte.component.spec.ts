import * as L from 'leaflet';
import { LIMITES_DEPLACEMENT, ZOOM_MIN, reglagesPour } from './carte.component';

describe('CarteComponent – limites', () => {
  it('reste sur la Tunisie : Tunis, Bizerte, Tozeur et Djerba dedans, ni Rome ni Alger', () => {
    for (const [lat, lon] of [[36.8, 10.18], [37.27, 9.87], [33.92, 8.13], [33.8, 10.85]]) {
      expect(LIMITES_DEPLACEMENT.contains([lat, lon])).toBe(true);
    }
    expect(LIMITES_DEPLACEMENT.contains([41.9, 12.5])).toBe(false);
    expect(LIMITES_DEPLACEMENT.contains([36.75, 3.06])).toBe(false);
    expect(ZOOM_MIN).toBe(6);
  });
});

describe('CarteComponent – plus de bande grise', () => {
  /** Une carte Leaflet dans un conteneur de taille donnée (jsdom ne calcule aucune mise en page). */
  function carteDe(largeur: number, hauteur: number): L.Map {
    const div = document.createElement('div');
    Object.defineProperty(div, 'clientWidth', { value: largeur, configurable: true });
    Object.defineProperty(div, 'clientHeight', { value: hauteur, configurable: true });
    document.body.appendChild(div);
    const carte = L.map(div);
    carte.setView([34, 9], 6);
    return carte;
  }

  const TUNISIE = L.latLngBounds([30.2, 7.5], [37.3, 11.6]);

  it('la vue au zoom minimum tient toujours dans les limites effectives, de 500 à 1 800 px de large', () => {
    for (const [largeur, hauteur] of [[500, 520], [800, 520], [1000, 600], [1200, 520], [1400, 800], [1800, 500]]) {
      const carte = carteDe(largeur, hauteur);
      const { limites, zoomMin } = reglagesPour(carte);
      carte.setMaxBounds(limites);
      carte.setMinZoom(zoomMin);
      carte.setView(limites.getCenter(), zoomMin, { animate: false });
      // tolérance d'un demi-pixel : le centrage de Leaflet arrondit à la graine de pixel (~0,01°)
      expect(limites.pad(0.01).contains(carte.getBounds())).toBe(true);
      carte.remove();
    }
  });

  it('la Tunisie entière reste affichable quelle que soit la forme du panneau', () => {
    for (const [largeur, hauteur] of [[500, 520], [800, 520], [1000, 600], [1200, 520], [1400, 800], [1800, 500]]) {
      const carte = carteDe(largeur, hauteur);
      const { limites, zoomMin } = reglagesPour(carte);
      carte.setMaxBounds(limites);
      carte.setMinZoom(zoomMin);
      carte.setView(L.latLngBounds([30.2, 7.5], [37.6, 11.6]).getCenter(), zoomMin, { animate: false });
      expect(carte.getBounds().contains(TUNISIE)).toBe(true);
      carte.remove();
    }
  });

  it("à zoom 6 la vue d'un panneau de bureau déborde les limites fixes : c'était la bande grise", () => {
    const carte = carteDe(1200, 520);
    expect(LIMITES_DEPLACEMENT.contains(carte.getBounds())).toBe(false);
    carte.remove();
  });

  it("sur un panneau en hauteur les limites restent celles d'origine : ni Rome ni Alger", () => {
    for (const [largeur, hauteur] of [[400, 900], [500, 900]]) {
      const { limites } = reglagesPour(carteDe(largeur, hauteur));
      expect(limites.contains(LIMITES_DEPLACEMENT)).toBe(true);
      expect(limites.contains([41.9, 12.5])).toBe(false);
      expect(limites.contains([36.75, 3.06])).toBe(false);
    }
  });

  it("sur un panneau large et bas, montrer la Tunisie entière impose de voir ses voisins : les limites s'élargissent", () => {
    const { limites } = reglagesPour(carteDe(1200, 520));
    expect(limites.contains(LIMITES_DEPLACEMENT)).toBe(true);
    expect(limites.getWest()).toBeLessThan(LIMITES_DEPLACEMENT.getWest());
  });

  it('sans taille connue (conteneur masqué), on garde les limites et le zoom par défaut', () => {
    const r = reglagesPour(carteDe(0, 0));
    expect(r.zoomMin).toBe(ZOOM_MIN);
    expect(r.limites).toBe(LIMITES_DEPLACEMENT);
  });
});
