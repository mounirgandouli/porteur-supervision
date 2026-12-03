-- Remplace l'ancien contournement Java (MiseAJourSchemaEquipements) : d'anciennes bases avaient pour clé primaire de
-- intervention_piece_remplacee (intervention_id, metriques). Le modèle courant utilise (intervention_id, domaine).
-- Sans effet sur une base qui a déjà la bonne clé ; aucune donnée n'est supprimée (la colonne metriques est conservée).
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.table_constraints tc
        JOIN information_schema.key_column_usage kcu
          ON tc.constraint_schema = kcu.constraint_schema
         AND tc.table_name = kcu.table_name
         AND tc.constraint_name = kcu.constraint_name
        WHERE tc.table_schema = current_schema()
          AND tc.table_name = 'intervention_piece_remplacee'
          AND tc.constraint_type = 'PRIMARY KEY'
          AND kcu.column_name = 'metriques'
    ) THEN
        ALTER TABLE intervention_piece_remplacee DROP CONSTRAINT intervention_piece_remplacee_pkey;
        ALTER TABLE intervention_piece_remplacee ALTER COLUMN metriques DROP NOT NULL;
        ALTER TABLE intervention_piece_remplacee
            ADD CONSTRAINT intervention_piece_remplacee_pkey PRIMARY KEY (intervention_id, domaine);
    END IF;
END
$$;
