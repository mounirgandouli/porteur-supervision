package tn.tukhnanutha.interventions;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Migrations Flyway contre un vrai PostgreSQL (activé par POSTGRES_TEST_URL, avec POSTGRES_TEST_USER et
 * POSTGRES_TEST_PASSWORD) : base neuve, et base créée par l'ancienne version (Hibernate) avec l'ancienne clé de
 * intervention_piece_remplacee et un doublon d'installation initiale. Un schéma jetable est créé puis supprimé.
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class MigrationsFlywayTest {

    private static final String SCHEMA = "interventions_migration_test";
    private final String url = System.getenv("POSTGRES_TEST_URL");
    private final String utilisateur = System.getenv("POSTGRES_TEST_USER");
    private final String motDePasse = System.getenv("POSTGRES_TEST_PASSWORD");

    private Connection connexion() throws SQLException {
        return DriverManager.getConnection(url, utilisateur, motDePasse);
    }

    private void executer(String sql) throws SQLException {
        try (Connection c = connexion(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private long compter(String sql) throws SQLException {
        try (Connection c = connexion(); Statement s = c.createStatement(); var r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }

    private Flyway flyway() {
        return Flyway.configure().dataSource(url, utilisateur, motDePasse).schemas(SCHEMA).defaultSchema(SCHEMA)
                .createSchemas(true).baselineOnMigrate(true).baselineVersion("1").locations("classpath:db/migration").load();
    }

    @BeforeEach
    @AfterEach
    void nettoyer() throws SQLException {
        executer("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Test
    void uneBaseNeuveRecoitTouteLeSchemaEtLaContrainteDUnicite() throws SQLException {
        var resultat = flyway().migrate();
        assertEquals(5, resultat.migrationsExecuted);
        String t = SCHEMA + ".evenement_equipement";
        executer("INSERT INTO " + t + "(acteur, action, date_evenement, domaine, numero_serie, porteur_code, reference, installation_initiale)"
                + " VALUES ('op','INSTALLATION_INITIALE', now(), 'ECRAN', 'S1', 'TN-SOU-001', 'R1', TRUE)");
        var doublon = assertThrows(SQLException.class, () -> executer("INSERT INTO " + t
                + "(acteur, action, date_evenement, domaine, numero_serie, porteur_code, reference, installation_initiale)"
                + " VALUES ('op','INSTALLATION_INITIALE', now(), 'ECRAN', 'S2', 'TN-SOU-001', 'R2', TRUE)"));
        assertTrue(doublon.getMessage().contains("uq_equipement_installation_initiale"), doublon.getMessage());
        // autre domaine ou autre Porteur : autorisé ; remplacements : illimités
        executer("INSERT INTO " + t + "(acteur, action, date_evenement, domaine, numero_serie, porteur_code, reference, installation_initiale)"
                + " VALUES ('op','INSTALLATION_INITIALE', now(), 'RESEAU', 'S3', 'TN-SOU-001', 'R3', TRUE)");
        for (int i = 0; i < 3; i++) {
            executer("INSERT INTO " + t + "(acteur, action, date_evenement, domaine, numero_serie, porteur_code, reference)"
                    + " VALUES ('tech','REMPLACEMENT', now(), 'ECRAN', 'S" + i + "', 'TN-SOU-001', 'RR" + i + "')");
        }
        assertEquals(5, compter("SELECT count(*) FROM " + t));
        // V5 : six pièces de démonstration (batteries : 3, seuil 2), stock jamais négatif, mouvements typés
        assertEquals(6, compter("SELECT count(*) FROM " + SCHEMA + ".piece"));
        assertEquals(3, compter("SELECT quantite FROM " + SCHEMA + ".piece WHERE reference = 'BATTERIE'"));
        assertEquals(2, compter("SELECT seuil_minimal FROM " + SCHEMA + ".piece WHERE reference = 'BATTERIE'"));
        assertThrows(SQLException.class, () -> executer("UPDATE " + SCHEMA + ".piece SET quantite = -1 WHERE reference = 'BATTERIE'"));
        executer("INSERT INTO " + SCHEMA + ".mouvement_stock(date_mouvement, piece_reference, quantite, type, intervention_id, auteur)"
                + " VALUES (now(), 'BATTERIE', -1, 'SORTIE_INTERVENTION', 1, 'technicien')");
        assertThrows(SQLException.class, () -> executer("INSERT INTO " + SCHEMA + ".mouvement_stock(date_mouvement, piece_reference,"
                + " quantite, type, auteur) VALUES (now(), 'INCONNUE', 1, 'REAPPROVISIONNEMENT', 'admin')"));
        // rejouer ne fait rien, et ne remet pas le stock à sa valeur de départ
        executer("UPDATE " + SCHEMA + ".piece SET quantite = 2 WHERE reference = 'BATTERIE'");
        assertEquals(0, flyway().migrate().migrationsExecuted);
        assertEquals(2, compter("SELECT quantite FROM " + SCHEMA + ".piece WHERE reference = 'BATTERIE'"));
    }

    @Test
    void uneBaseCreeeParLAncienneVersionEstReprisePuisMigreeSansPerteDeDonnees() throws SQLException {
        executer("CREATE SCHEMA " + SCHEMA);
        String s = SCHEMA + ".";
        // état de l'ancienne version : clé de la pièce sur (intervention_id, metriques), colonne metriques obligatoire
        executer("CREATE TABLE " + s + "intervention (id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, porteur_code varchar(32) NOT NULL)");
        executer("CREATE TABLE " + s + "intervention_piece_remplacee (intervention_id bigint NOT NULL REFERENCES " + s
                + "intervention(id), metriques varchar(255) NOT NULL, domaine varchar(16) NOT NULL, numero_serie varchar(120) NOT NULL,"
                + " reference_piece varchar(100) NOT NULL, PRIMARY KEY (intervention_id, metriques))");
        executer("CREATE TABLE " + s + "evenement_equipement (id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, acteur varchar(100) NOT NULL,"
                + " action varchar(24) NOT NULL, date_evenement timestamptz NOT NULL, domaine varchar(16) NOT NULL, intervention_id bigint,"
                + " numero_serie varchar(120) NOT NULL, porteur_code varchar(32) NOT NULL, reference varchar(100) NOT NULL,"
                + " reference_precedente varchar(100), serie_precedente varchar(120))");
        executer("INSERT INTO " + s + "intervention(porteur_code) VALUES ('TN-SOU-001')");
        executer("INSERT INTO " + s + "intervention_piece_remplacee VALUES (1, 'BATTERIE_PCT', 'ENERGIE', 'SN', 'REF')");
        // deux installations initiales pour le même équipement (course d'avant la contrainte)
        for (String serie : new String[]{"A", "B"}) {
            executer("INSERT INTO " + s + "evenement_equipement(acteur, action, date_evenement, domaine, numero_serie, porteur_code, reference)"
                    + " VALUES ('op','INSTALLATION_INITIALE', now(), 'ECRAN', '" + serie + "', 'TN-SOU-001', 'R" + serie + "')");
        }

        var resultat = flyway().migrate();
        assertEquals(4, resultat.migrationsExecuted, "V1 est reprise comme référence ; V2, V3, V4 et V5 s'exécutent");
        assertEquals(6, compter("SELECT count(*) FROM " + s + "piece"));

        // V2 : nouvelle clé (intervention_id, domaine), donnée et colonne conservées, metriques facultative
        assertEquals(1, compter("SELECT count(*) FROM " + s + "intervention_piece_remplacee WHERE metriques = 'BATTERIE_PCT'"));
        assertEquals(1, compter("SELECT count(*) FROM information_schema.key_column_usage WHERE table_schema = '" + SCHEMA
                + "' AND table_name = 'intervention_piece_remplacee' AND constraint_name = 'intervention_piece_remplacee_pkey'"
                + " AND column_name = 'domaine'"));
        executer("INSERT INTO " + s + "intervention_piece_remplacee(intervention_id, domaine, numero_serie, reference_piece) VALUES (1, 'RESEAU', 'S', 'R')");
        // V3 : aucune donnée supprimée, seule la plus ancienne installation est marquée
        assertEquals(2, compter("SELECT count(*) FROM " + s + "evenement_equipement"));
        assertEquals(1, compter("SELECT count(*) FROM " + s + "evenement_equipement WHERE installation_initiale"));
        assertEquals("RA", texte("SELECT reference FROM " + s + "evenement_equipement WHERE installation_initiale"));
    }

    private String texte(String sql) throws SQLException {
        try (Connection c = connexion(); Statement st = c.createStatement(); var r = st.executeQuery(sql)) {
            r.next();
            return r.getString(1);
        }
    }
}
