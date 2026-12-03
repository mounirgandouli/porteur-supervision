package tn.tukhnanutha.parc.evenement;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.parc.ParcProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigKafkaTest {

    @Test
    void leTopicParcEstCompacteCarSaFicheParPorteurNeDoitJamaisExpirer() {
        var topic = new ConfigKafka().topicParc(new ParcProperties(null, new ParcProperties.Kafka(true, "parc")));

        assertEquals("parc", topic.name());
        assertEquals("compact", topic.configs().get("cleanup.policy"));
        assertEquals(1, topic.numPartitions());
    }
}
