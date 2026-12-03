package tn.tukhnanutha.incidents;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Migrations Flyway contre un vrai PostgreSQL (activé par POSTGRES_TEST_URL, avec POSTGRES_TEST_USER et
 * POSTGRES_TEST_PASSWORD) dans un schéma jetable. Hibernate valide ensuite ce schéma au démarrage du service réel.
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class MigrationsFlywayTest {

    private static final String SCHEMA = "incidents_migration_test";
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

    @BeforeEach
    @AfterEach
    void nettoyer() throws SQLException {
        executer("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Test
    void uneBaseNeuveRecoitToutLeSchemaEtSesContraintes() throws SQLException {
        var resultat = Flyway.configure().dataSource(url, utilisateur, motDePasse).schemas(SCHEMA).defaultSchema(SCHEMA)
                .createSchemas(true).locations("classpath:db/migration").load().migrate();
        assertEquals(2, resultat.migrationsExecuted);
        assertEquals(7, compter("select count(*) from information_schema.tables where table_schema = '" + SCHEMA + "' "
                + "and table_name in ('incident','incident_alerte','incident_intervention','incident_evenement','incident_escalade','sla_config','notification_courriel')"));
        executer("insert into " + SCHEMA + ".incident (porteur_code, statut, priorite, cree_le) "
                + "values ('TN-SOU-001', 'OUVERT', 'CRITIQUE', now())");
        executer("insert into " + SCHEMA + ".incident_alerte (incident_id, alerte_id, type, statut, ouverte_le) "
                + "select id, 5, 'REGLE', 'OUVERTE', now() from " + SCHEMA + ".incident");
        // une alerte n'appartient qu'à un incident
        assertThrows(SQLException.class, () -> executer("insert into " + SCHEMA + ".incident_alerte "
                + "(incident_id, alerte_id, type, statut, ouverte_le) select id, 5, 'REGLE', 'OUVERTE', now() from " + SCHEMA + ".incident"));
        assertThrows(SQLException.class, () -> executer("update " + SCHEMA + ".incident set statut = 'INCONNU'"));
    }
}
