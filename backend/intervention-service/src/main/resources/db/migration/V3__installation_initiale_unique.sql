-- Une seule installation initiale par équipement (Porteur + domaine), garantie par la base.
-- La colonne vaut TRUE pour l'installation initiale et NULL pour un remplacement ; les NULL étant distincts dans une
-- contrainte d'unicité, les remplacements restent illimités.
ALTER TABLE evenement_equipement ADD COLUMN IF NOT EXISTS installation_initiale boolean;

-- Reprise de l'existant : la plus ancienne installation initiale de chaque équipement est marquée. Un éventuel doublon
-- (course entre deux demandes avant cette contrainte) reste dans le journal, sans marque, plutôt que d'être supprimé.
UPDATE evenement_equipement e
   SET installation_initiale = TRUE
 WHERE e.action = 'INSTALLATION_INITIALE'
   AND e.installation_initiale IS NULL
   AND e.id = (SELECT MIN(x.id) FROM evenement_equipement x
                WHERE x.porteur_code = e.porteur_code AND x.domaine = e.domaine
                  AND x.action = 'INSTALLATION_INITIALE');

ALTER TABLE evenement_equipement
    ADD CONSTRAINT uq_equipement_installation_initiale UNIQUE (porteur_code, domaine, installation_initiale);
