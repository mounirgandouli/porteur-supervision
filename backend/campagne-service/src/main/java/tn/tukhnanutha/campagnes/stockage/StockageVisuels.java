package tn.tukhnanutha.campagnes.stockage;

/** Stockage des fichiers de visuels, adressés par un nom généré (jamais par le nom d'origine). */
public interface StockageVisuels {

    void ecrire(String nom, byte[] octets);

    byte[] lire(String nom);

    void supprimer(String nom);
}
