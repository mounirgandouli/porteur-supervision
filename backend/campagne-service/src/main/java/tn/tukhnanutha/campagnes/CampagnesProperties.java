package tn.tukhnanutha.campagnes;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * @param dossierVisuels    dossier de stockage des visuels (volume Docker)
 * @param fuseau            fuseau des dates de campagne (Africa/Tunis)
 * @param sourceHeure       SIMULEE (heure des mesures du simulateur) ou REELLE
 * @param originesAutorisees origines CORS
 */
@ConfigurationProperties(prefix = "campagnes")
public record CampagnesProperties(String dossierVisuels, String fuseau, String sourceHeure,
                                  List<String> originesAutorisees) {
}
