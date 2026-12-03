package tn.tukhnanutha.campagnes;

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
 * POSTGRES_TEST_PASSWORD) dans un schéma jetable.
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
class MigrationsFlywayTest {

    private static final String SCHEMA = "campagnes_migration_test";
    private final String url = System.getenv("POSTGRES_TEST_URL");
    private final String utilisateur = System.getenv("POSTGRES_TEST_USER");
    private final String motDePasse = System.getenv("POSTGRES_TEST_PASSWORD");

    private void executer(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, utilisateur, motDePasse); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private long compter(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, utilisateur, motDePasse); Statement s = c.createStatement();
             var r = s.executeQuery(sql)) {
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
        assertEquals(3, resultat.migrationsExecuted);
        assertEquals(7, compter("select count(*) from information_schema.tables where table_schema = '" + SCHEMA + "' "
                + "and table_name in ('annonceur','campagne','campagne_ecran','visuel','commande_diffusion','diffusion_cumul','interruption_diffusion')"));
        executer("insert into " + SCHEMA + ".annonceur (nom, contact_nom, contact_courriel, secteur) "
                + "values ('Délice', 'Sami', 's@d.tn', 'COMMERCE')");
        // le nom d'un annonceur est unique sans tenir compte de la casse ; un contact est obligatoire
        assertThrows(SQLException.class, () -> executer("insert into " + SCHEMA + ".annonceur "
                + "(nom, contact_nom, contact_courriel, secteur) values ('DÉLICE', 'X', 'x@d.tn', 'AUTRE')"));
        assertThrows(SQLException.class, () -> executer("insert into " + SCHEMA + ".annonceur "
                + "(nom, contact_nom, secteur) values ('Sans contact', 'X', 'AUTRE')"));
        executer("insert into " + SCHEMA + ".campagne (annonceur_id, titre, date_debut, date_fin, creneaux, statut) "
                + "select id, 'Soldes', date '2026-11-12', date '2026-11-20', '18:00-20:00', 'BROUILLON' from " + SCHEMA + ".annonceur");
        assertThrows(SQLException.class, () -> executer("update " + SCHEMA + ".campagne set statut = 'INCONNU'"));
        assertThrows(SQLException.class, () -> executer("update " + SCHEMA + ".campagne set date_fin = date '2026-11-01'"));
        executer("insert into " + SCHEMA + ".campagne_ecran select id, 'TN-TUN-001' from " + SCHEMA + ".campagne");
        assertThrows(SQLException.class, () -> executer("insert into " + SCHEMA + ".campagne_ecran "
                + "select id, 'TN-TUN-001' from " + SCHEMA + ".campagne"));
    }
}
