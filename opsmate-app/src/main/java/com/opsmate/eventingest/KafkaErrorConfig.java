package com.opsmate.eventingest;

import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import java.util.Map;

/**
 * Poison-message handling: retry 3 times, 1 s apart, then publish to "<topic>.DLT" and move on, so one bad
 * message can never block the partition. Monitor the DLT (alert on any message) and replay after a fix.
 * Spring Boot wires this DefaultErrorHandler into the listener container automatically.
 */
@Configuration
class KafkaErrorConfig {

    @Bean
    KafkaTemplate<String, String> dltKafkaTemplate(KafkaProperties props) {
        Map<String, Object> cfg = props.buildProducerProperties();
        cfg.put("key.serializer", StringSerializer.class);
        cfg.put("value.serializer", StringSerializer.class);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(cfg));
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> dltKafkaTemplate) {
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(dltKafkaTemplate), new FixedBackOff(1000L, 3));
    }
}
