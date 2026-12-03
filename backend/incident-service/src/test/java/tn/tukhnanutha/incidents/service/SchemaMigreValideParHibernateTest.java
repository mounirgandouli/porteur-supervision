package tn.tukhnanutha.incidents.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Démarre le service comme en production contre un vrai PostgreSQL : Flyway migre, Hibernate VALIDE le schéma
 * (ddl-auto=validate), puis un incident complet est écrit et relu. Activé par POSTGRES_TEST_URL.
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
@SpringBootTest
@Import(ConfigTestIncidents.class)
class SchemaMigreValideParHibernateTest {

    private static final String SCHEMA = "incidents_validation_test";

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

    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired ConfigTestIncidents.PublicateurMemoire publicateur;

    @Test
    void leSchemaMigreCorrespondAuxEntitesEtUnIncidentSeRelit() {
        incidents.deleteAll();
        service.traiterAlerte(new AlerteRecue(424242L, "TN-SOU-001", "Batterie", "BATTERIE_PCT", Severite.CRITIQUE,
                StatutAlerte.OUVERTE, "Batterie à 8 %", Instant.parse("2026-11-04T10:00:00Z"), null, TypeAlerte.REGLE));
        assertEquals(1, incidents.count());
        assertEquals(1, publicateur.dernier().alertes().size());
        assertEquals(1, publicateur.dernier().evenements().size());
    }
}
