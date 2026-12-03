package tn.tukhnanutha.simulateur.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Paramètres du simulateur (application.yml ou variables d'environnement
 * SIMULATEUR_NOMBRE_PORTEURS, SIMULATEUR_ACCELERATION, ...).
 *
 * @param nombrePorteurs    taille du jeu de données initial, créé dans le service Parc s'il est vide
 * @param intervalleMs      période réelle entre deux envois, en millisecondes
 * @param acceleration      facteur de temps : 60 = une journée simulée en 24 minutes, 288 = en 5 minutes
 * @param heureDepart       heure simulée au démarrage (0-24)
 * @param probabilitePanne  probabilité qu'un Porteur sain tombe en panne à chaque envoi
 * @param pannesAleatoires false = aucune panne aléatoire (démonstration : seules les pannes injectées apparaissent)
 * @param graine            graine aléatoire pour rejouer exactement le même scénario
 * @param probabiliteEchecCommande part des commandes à distance qui échouent (pour tester le statut ECHOUEE)
 * @param dureeRedemarrageMs durée réelle d'un REDEMARRER_COEUR avant l'accusé EXECUTEE
 */
@ConfigurationProperties(prefix = "simulateur")
public record SimulateurProperties(
        int nombrePorteurs,
        long intervalleMs,
        double acceleration,
        double heureDepart,
        double probabilitePanne,
        boolean pannesAleatoires,
        long graine,
        double probabiliteEchecCommande,
        long dureeRedemarrageMs
) {
}
