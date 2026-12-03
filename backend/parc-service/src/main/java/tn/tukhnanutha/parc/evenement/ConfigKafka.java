package tn.tukhnanutha.parc.evenement;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import tn.tukhnanutha.parc.ParcProperties;

@Configuration
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ConfigKafka {

    /**
     * Créé au démarrage s'il n'existe pas. Une seule partition : l'ordre global des événements est conservé.
     * Le topic est <b>compacté</b> (clé = code du Porteur) : le dernier événement de chaque Porteur, qui porte sa fiche
     * complète, n'est jamais effacé par la rétention. Pour un topic déjà créé avec la rétention par défaut, la
     * politique est modifiée en place par {@code spring.kafka.admin.modify-topic-configs} (modification de
     * configuration seule : aucun message n'est supprimé), puis {@link RepublicationParc} réécrit la fiche des
     * Porteurs dont les événements avaient déjà expiré.
     */
    @Bean
    public NewTopic topicParc(ParcProperties proprietes) {
        return TopicBuilder.name(proprietes.kafka().topic()).partitions(1).replicas(1)
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_COMPACT)
                .build();
    }
}
