package tn.tukhnanutha.telemetrie.web;

import tn.tukhnanutha.telemetrie.diffusion.ChangementStatut;
import tn.tukhnanutha.telemetrie.diffusion.MesureDiffusee;
import tn.tukhnanutha.telemetrie.diffusion.PublicateurSupervision;

import java.util.ArrayList;
import java.util.List;

/** Remplace Kafka dans les tests : garde les mesures et changements de statut diffusés. */
class PublicateurSupervisionMemoire implements PublicateurSupervision {

    private final List<MesureDiffusee> mesures = new ArrayList<>();
    private final List<ChangementStatut> statuts = new ArrayList<>();

    @Override
    public synchronized void publierMesure(MesureDiffusee mesure) {
        mesures.add(mesure);
    }

    @Override
    public synchronized void publierStatut(ChangementStatut changement) {
        statuts.add(changement);
    }

    synchronized List<MesureDiffusee> mesures() {
        return List.copyOf(mesures);
    }

    synchronized List<ChangementStatut> statuts() {
        return List.copyOf(statuts);
    }

    synchronized void vider() {
        mesures.clear();
        statuts.clear();
    }
}
