import { TestBed } from '@angular/core/testing';
import { IaService } from '../../core/api/ia.service';
import { iaDeTest } from '../../core/api/ia.testing';
import { ReponseAssistant } from '../../core/modeles';
import { AssistantIaComponent } from './assistant-ia.component';

const extraits: ReponseAssistant = {
  reponse: 'Sous 20 %, une alerte « Batterie faible » s’ouvre.',
  phrasesCles: ['Sous 20 %, une alerte « Batterie faible » s’ouvre.'],
  sources: [
    { fichier: 'alertes.md', section: 'Alertes', extrait: 'Intro. Sous 20 %, une alerte « Batterie faible » s’ouvre. Fin.', origine: 'DOCUMENTATION' },
    { fichier: 'Intervention #12', section: 'Porteur TN-SOU-001', extrait: 'Intervention #12 – Batterie remplacée.', origine: 'RETOUR_EXPERIENCE' },
  ],
  mode: 'extraits',
};

describe('AssistantIaComponent', () => {
  function creer(api: object) {
    TestBed.configureTestingModule({ imports: [AssistantIaComponent], providers: [{ provide: IaService, useValue: api }] });
    const f = TestBed.createComponent(AssistantIaComponent);
    f.detectChanges();
    return f;
  }
  function poser(f: ReturnType<typeof creer>, texte: string) {
    const e: HTMLElement = f.nativeElement;
    const zone = e.querySelector('textarea') as HTMLTextAreaElement;
    zone.value = texte;
    zone.dispatchEvent(new Event('input'));
    f.detectChanges();
    (e.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    return e;
  }

  it('affiche la mention de vérification et désactive le bouton sans question', () => {
    const e: HTMLElement = creer(iaDeTest()).nativeElement;
    expect(e.textContent).toContain('Réponse fondée sur la documentation du projet ; à vérifier.');
    expect((e.querySelector('button') as HTMLButtonElement).disabled).toBe(true);
  });

  it('mode extraits : badge explicite, phrases surlignées, sources avec extrait', () => {
    const e = poser(creer(iaDeTest([], extraits)), 'batterie faible ?');
    expect(e.querySelector('[data-badge]')?.textContent?.trim()).toBe('Recherche documentaire (sans génération)');
    expect(e.querySelectorAll('ul.phrases mark').length).toBe(1);
    expect(e.textContent).toContain('alertes.md · Alertes');
    expect(e.querySelector('.extrait mark')?.textContent).toContain('Batterie faible');
    const badges = Array.from(e.querySelectorAll('[data-origine]')).map((b) => b.textContent?.trim());
    expect(badges).toEqual(['Documentation', "Retour d'expérience"]);
  });

  it('mode généré : badge « Réponse générée » sans surlignage', () => {
    const e = poser(creer(iaDeTest([], { ...extraits, mode: 'genere', phrasesCles: [], reponse: 'Réponse [1].' })), 'batterie faible ?');
    expect(e.querySelector('[data-badge]')?.textContent?.trim()).toBe('Réponse générée');
    expect(e.querySelector('.texte')?.textContent).toContain('Réponse [1].');
    expect(e.querySelector('ul.phrases')).toBeNull();
  });

  it('transmet la question et le Porteur', () => {
    const api = { interroger: jest.fn().mockReturnValue(iaDeTest([], extraits).interroger()) };
    const f = creer(api);
    f.componentRef.setInput('codePorteur', 'TN-TUN-001');
    poser(f, 'batterie faible ?');
    expect(api.interroger).toHaveBeenCalledWith('batterie faible ?', 'TN-TUN-001');
  });

  it('page IA : le Porteur saisi est transmis, sinon rien', () => {
    const api = { interroger: jest.fn().mockReturnValue(iaDeTest([], extraits).interroger()) };
    const f = creer(api);
    f.componentRef.setInput('choixPorteur', true);
    f.detectChanges();
    const e: HTMLElement = f.nativeElement;
    const champ = e.querySelector('input.porteur') as HTMLInputElement;
    champ.value = ' TN-SOU-001 ';
    champ.dispatchEvent(new Event('input'));
    poser(f, 'batterie remplacée ?');
    expect(api.interroger).toHaveBeenCalledWith('batterie remplacée ?', 'TN-SOU-001');
  });

  it('erreur de service : message sans détail technique', () => {
    const e = poser(creer(iaDeTest()), 'batterie faible ?');
    expect(e.querySelector('[role=alert]')?.textContent).toContain('momentanément indisponible');
  });
});
