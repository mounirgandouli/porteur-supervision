package tn.tukhnanutha.interventions.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.depot.InterventionRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Démarre le service comme en production contre un vrai PostgreSQL : Flyway migre, Hibernate VALIDE le schéma
 * (ddl-auto=validate) ; le contexte ne démarre pas si une entité ne correspond pas aux migrations.
 * Activé par POSTGRES_TEST_URL (voir MigrationsFlywayTest).
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
@SpringBootTest
@Import(ConfigTestInterventions.class)
class SchemaMigreValideParHibernateTest {

    private static final String SCHEMA = "interventions_validation_test";

    @DynamicPropertySource
    static void proprietes(DynamicPropertyRegistry registre) {
        registre.add("spring.datasource.url", () -> System.getenv("POSTGRES_TEST_URL"));
        registre.add("spring.datasource.username", () -> System.getenv("POSTGRES_TEST_USER"));
        registre.add("spring.datasource.password", () -> System.getenv("POSTGRES_TEST_PASSWORD"));
        registre.add("spring.flyway.enabled", () -> "true");
        registre.add("spring.flyway.schemas", () -> SCHEMA);
        registre.add("spring.flyway.default-schema", () -> SCHEMA);
        registre.add("spring.flyway.create-schemas", () -> "true");
        registre.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registre.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
    }

    @Autowired InterventionRepository interventions;
    @Autowired EvenementEquipementRepository equipements;

    @Test
    void leSchemaMigreCorrespondAuxEntitesEtLesDepotsFonctionnent() {
        assertEquals(0, interventions.count() + equipements.count());
    }
}
