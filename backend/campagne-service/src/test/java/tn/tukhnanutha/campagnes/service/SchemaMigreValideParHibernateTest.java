package tn.tukhnanutha.campagnes.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Démarre le service comme en production contre un vrai PostgreSQL : Flyway migre, Hibernate VALIDE le schéma, puis une
 * campagne est écrite et relue. Activé par POSTGRES_TEST_URL.
 */
@EnabledIfEnvironmentVariable(named = "POSTGRES_TEST_URL", matches = ".+")
@SpringBootTest
@Import(ConfigTestCampagnes.class)
class SchemaMigreValideParHibernateTest {

    private static final String SCHEMA = "campagnes_validation_test";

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

    @Autowired CampagneService service;

    @Test
    void leSchemaMigreCorrespondAuxEntitesEtUneCampagneSeRelit() {
        var annonceur = service.creerAnnonceur("Annonceur " + System.nanoTime(), "Sami", "s@d.tn", null,
                SecteurAnnonceur.COMMERCE);
        var vue = service.creer(new CampagneService.DonneesCampagne(annonceur.id(), "Soldes",
                new PeriodeCampagne(LocalDate.of(2026, 11, 12), LocalDate.of(2026, 11, 20)),
                List.of(new Creneau(LocalTime.of(18, 0), LocalTime.of(20, 0))),
                new Ciblage(Set.of("Tunis"), null, null)));
        var relue = service.obtenir(vue.campagne().id());
        assertEquals("Soldes", relue.campagne().titre());
        assertEquals(1, service.lister(Optional.empty(), Optional.of(annonceur.id()), Optional.empty()).size());
    }
}
