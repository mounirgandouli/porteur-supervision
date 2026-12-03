package tn.tukhnanutha.utilisateurs.domaine;

import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RegleCompteTest {

    @Test
    void unResponsableDoitAvoirUneFiliale() {
        assertEquals(Filiale.TPUB, RegleCompte.filialePour(RoleMetier.RESPONSABLE_FILIALE, Filiale.TPUB));
        var e = assertThrows(OperationRefuseeException.class,
                () -> RegleCompte.filialePour(RoleMetier.RESPONSABLE_FILIALE, null));
        assertEquals("Un responsable de filiale doit avoir une filiale", e.getMessage());
    }

    @Test
    void lesAutresRolesNOntPasDeFiliale() {
        for (RoleMetier role : new RoleMetier[]{RoleMetier.ADMIN, RoleMetier.OPERATEUR, RoleMetier.TECHNICIEN, RoleMetier.DIRECTION}) {
            assertNull(RegleCompte.filialePour(role, Filiale.TPUB), role + " : filiale ignorée");
        }
    }

    @Test
    void unAdminNeSeRetirePasSonRoleNiNeSeDesactive() {
        assertThrows(OperationRefuseeException.class, () -> RegleCompte.verifierChangementDeRole("moi", "moi", RoleMetier.OPERATEUR));
        assertDoesNotThrow(() -> RegleCompte.verifierChangementDeRole("moi", "moi", RoleMetier.ADMIN));
        assertDoesNotThrow(() -> RegleCompte.verifierChangementDeRole("moi", "autre", RoleMetier.TECHNICIEN));
        assertThrows(OperationRefuseeException.class, () -> RegleCompte.verifierDesactivation("moi", "moi"));
        assertDoesNotThrow(() -> RegleCompte.verifierDesactivation("moi", "autre"));
    }

    @Test
    void lesMotsDePasseTemporairesSontRobustesEtLisibles() {
        GenerateurMotDePasse generateur = new GenerateurMotDePasse(new SecureRandom());
        Set<String> vus = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String mdp = generateur.generer();
            assertEquals(GenerateurMotDePasse.LONGUEUR, mdp.length());
            assertTrue(mdp.chars().anyMatch(Character::isUpperCase), mdp);
            assertTrue(mdp.chars().anyMatch(Character::isLowerCase), mdp);
            assertTrue(mdp.chars().anyMatch(Character::isDigit), mdp);
            assertTrue(mdp.chars().anyMatch(c -> "!#%+=?@".indexOf(c) >= 0), mdp);
            assertTrue(mdp.chars().noneMatch(c -> "0O1lI".indexOf(c) >= 0), "caractère ambigu dans " + mdp);
            vus.add(mdp);
        }
        assertEquals(200, vus.size(), "pas de doublon");
    }

    @Test
    void unAleatoireFixeDonneLeMemeMotDePasse() {
        assertEquals(new GenerateurMotDePasse(new Random(7)).generer(), new GenerateurMotDePasse(new Random(7)).generer());
    }
}
