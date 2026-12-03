package tn.tukhnanutha.parc.mqtt;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface IdentifiantsMqttRepository extends JpaRepository<IdentifiantMqtt, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from IdentifiantMqtt i where i.code = :code")
    Optional<IdentifiantMqtt> verrouiller(@Param("code") String code);

    @Query("select i.code from IdentifiantMqtt i where i.secretChiffre is not null")
    java.util.List<String> codesAvecSecret();

    /** Pierres tombales : comptes révoqués, sans secret. */
    @Query("select i.code from IdentifiantMqtt i where i.secretChiffre is null")
    java.util.List<String> codesRevoques();

    @Query("select i.code from IdentifiantMqtt i where i.secretChiffre is not null and i.alignee = true")
    java.util.List<String> codesAlignes();

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW) // appelé aussi après commit
    @Modifying
    @Query("update IdentifiantMqtt i set i.alignee = true where i.code = :code and i.secretChiffre is not null")
    int marquerAlignee(@Param("code") String code);
}
