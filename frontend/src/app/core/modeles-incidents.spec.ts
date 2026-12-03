import { compteurSla, depuisAlertePreventive, depuisIncident, depuisIncidentPreventif, formaterDuree } from './modeles';
import { incident } from './api/incidents.testing';

describe('incidents : durées et compteurs SLA', () => {
  it('formate les durées', () => {
    expect(formaterDuree(45)).toBe('45 s');
    expect(formaterDuree(605)).toBe('10 min 05 s');
    expect(formaterDuree(3 * 3600 + 44 * 60)).toBe('3 h 44');
    expect(formaterDuree(2 * 86400 + 4 * 3600)).toBe('2 j 4 h');
    expect(formaterDuree(-120)).toBe('2 min 00 s');
  });

  it("le compteur indique le temps restant, l'urgence proche ou le dépassement", () => {
    expect(compteurSla(null)).toBeNull();
    expect(compteurSla(3600)).toEqual({ texte: 'Reste 1 h 00', urgence: 'ok' });
    expect(compteurSla(600)).toEqual({ texte: 'Reste 10 min 00 s', urgence: 'bientot' });
    expect(compteurSla(-190)).toEqual({ texte: 'Dépassé de 3 min 10 s', urgence: 'depasse' });
  });

  it("le pré-remplissage d'une intervention reprend le Porteur, l'incident et l'alerte principale", () => {
    const pre = depuisIncident(incident(42));
    expect(pre).toMatchObject({ porteur: 'TN-SOU-001', incident: 42, alerte: 41, priorite: 'URGENTE' });
    expect(pre.titre).toBe('Incident INC-0042 : Batterie à 8 %');
    expect(depuisIncident(incident(1, { priorite: 'MOYENNE' })).priorite).toBe('NORMALE');
    expect(depuisIncident(incident(1, { priorite: 'BASSE' })).priorite).toBe('BASSE');
  });

  it("sans alerte active visible (technicien), le pré-remplissage n'a pas d'alerte", () => {
    const i = incident(5);
    i.alertes = [{ ...i.alertes[0], alerteId: null }];
    expect(depuisIncident(i).alerte).toBeUndefined();
  });
});

describe('contrôle préventif depuis une prédiction', () => {
  it('prérempli : nature préventive, domaine de la métrique, alerte et texte de la prédiction', () => {
    const pre = depuisAlertePreventive({ id: 7, porteurCode: 'TN-SOU-001', message: 'Autonomie prévue 2,0 h, risque 80/100', metrique: 'BATTERIE_PCT' });
    expect(pre).toMatchObject({ porteur: 'TN-SOU-001', alerte: 7, nature: 'PREVENTIVE', domaine: 'ENERGIE' });
    expect(pre.description).toContain('Autonomie prévue 2,0 h');
    expect(pre.incident).toBeUndefined();
  });

  it("un incident dont toutes les alertes actives sont préventives lie l'incident et l'alerte", () => {
    const i = incident(3);
    i.alertes = [{ ...i.alertes[0], alerteId: 7, type: 'PREDICTION', statut: 'OUVERTE', metrique: 'BATTERIE_PCT' }];
    expect(depuisIncidentPreventif(i)).toMatchObject({ incident: 3, alerte: 7, nature: 'PREVENTIVE' });
  });

  it("n'est pas proposé dès qu'une alerte de règle est active", () => {
    const i = incident(3);
    i.alertes = [{ ...i.alertes[0], alerteId: 7, type: 'PREDICTION', statut: 'OUVERTE' }, { ...i.alertes[0], type: 'REGLE', statut: 'OUVERTE' }];
    expect(depuisIncidentPreventif(i)).toBeNull();
    i.alertes = [];
    expect(depuisIncidentPreventif(i)).toBeNull();
  });
});
