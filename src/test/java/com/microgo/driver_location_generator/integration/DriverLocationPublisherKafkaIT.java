package com.microgo.driver_location_generator.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.microgo.driver_location_generator.domain.DriverGeoState;
import com.microgo.driver_location_generator.domain.GeoPoint;
import com.microgo.driver_location_generator.enums.DriverStatus;
import com.microgo.driver_location_generator.enums.LondonScenario;
import com.microgo.driver_location_generator.enums.LondonZone;
import com.microgo.driver_location_generator.kafka.configuration.KafkaTopicProperties;
import com.microgo.driver_location_generator.kafka.publisher.DriverLocationPublisher;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the real producer path for all five published topics: the service's own
 * KafkaTemplate, JSON serializer and microgo.topics.* binding, verified by consuming
 * the raw records back from the broker.
 */
class DriverLocationPublisherKafkaIT extends KafkaIntegrationTestSupport {

    private static final String DRIVER_ID = "publisher-it-driver";
    private static final String RIDE_ID = "ride-publisher-it";

    @Autowired
    private DriverLocationPublisher publisher;

    @Autowired
    private KafkaTopicProperties topics;

    @Test
    void publishesAllFiveEventTypesWithDriverIdKeysAndJsonPayloads() {
        DriverGeoState state = DriverGeoState.builder()
                .driverId(DRIVER_ID)
                .driverDisplayId("DRV-PUBLISHER-IT")
                .status(DriverStatus.IDLE)
                .scenario(LondonScenario.CONCERT_RAIN)
                .currentPosition(GeoPoint.builder().latitude(51.5074).longitude(-0.1278).build())
                .currentZone(LondonZone.CENTRAL_LONDON)
                .available(true)
                .tickSequence(7L)
                .updatedAt(Instant.now())
                .build();

        publisher.publishLocationUpdated(state);
        publisher.publishZoneEntered(state);
        publisher.publishReachedPickup(DRIVER_ID, RIDE_ID);
        publisher.publishReachedDestination(DRIVER_ID, RIDE_ID);
        publisher.publishBecameAvailable(DRIVER_ID);

        Map<String, ConsumerRecord<String, String>> byTopic = consumeOwnRecords(List.of(
                topics.getDriverLocationUpdated(),
                topics.getDriverZoneEntered(),
                topics.getDriverReachedPickup(),
                topics.getDriverReachedDestination(),
                topics.getDriverAvailable()));

        JsonNode locationUpdated = payload(byTopic, topics.getDriverLocationUpdated());
        assertThat(locationUpdated.get("driverId").asText()).isEqualTo(DRIVER_ID);
        assertThat(locationUpdated.get("driverDisplayId").asText()).isEqualTo("DRV-PUBLISHER-IT");
        assertThat(locationUpdated.get("status").asText()).isEqualTo(DriverStatus.IDLE.name());
        assertThat(locationUpdated.get("zone").asText()).isEqualTo(LondonZone.CENTRAL_LONDON.name());
        assertThat(locationUpdated.get("latitude").asDouble()).isEqualTo(51.5074);
        assertThat(locationUpdated.get("longitude").asDouble()).isEqualTo(-0.1278);
        assertThat(locationUpdated.get("available").asBoolean()).isTrue();
        assertThat(locationUpdated.get("tickSequence").asLong()).isEqualTo(7L);

        JsonNode zoneEntered = payload(byTopic, topics.getDriverZoneEntered());
        assertThat(zoneEntered.get("driverId").asText()).isEqualTo(DRIVER_ID);
        assertThat(zoneEntered.get("zone").asText()).isEqualTo(LondonZone.CENTRAL_LONDON.name());

        JsonNode reachedPickup = payload(byTopic, topics.getDriverReachedPickup());
        assertThat(reachedPickup.get("driverId").asText()).isEqualTo(DRIVER_ID);
        assertThat(reachedPickup.get("rideId").asText()).isEqualTo(RIDE_ID);

        JsonNode reachedDestination = payload(byTopic, topics.getDriverReachedDestination());
        assertThat(reachedDestination.get("driverId").asText()).isEqualTo(DRIVER_ID);
        assertThat(reachedDestination.get("rideId").asText()).isEqualTo(RIDE_ID);

        JsonNode becameAvailable = payload(byTopic, topics.getDriverAvailable());
        assertThat(becameAvailable.get("driverId").asText()).isEqualTo(DRIVER_ID);
        assertThat(becameAvailable.get("occurredAt")).isNotNull();
    }

    /**
     * Reads every listed topic from the beginning and keeps the last record keyed by
     * this test's driver id, so records produced by sibling IT classes sharing the
     * broker never bleed into the assertions.
     */
    private Map<String, ConsumerRecord<String, String>> consumeOwnRecords(List<String> topicNames) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "publisher-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        Map<String, ConsumerRecord<String, String>> byTopic = new HashMap<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            consumer.subscribe(topicNames);
            long deadline = System.currentTimeMillis() + Duration.ofSeconds(30).toMillis();
            while (byTopic.size() < topicNames.size() && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(consumerRecord -> {
                    if (DRIVER_ID.equals(consumerRecord.key())) {
                        byTopic.put(consumerRecord.topic(), consumerRecord);
                    }
                });
            }
        }
        assertThat(byTopic.keySet())
                .as("topics that received a record keyed by %s", DRIVER_ID)
                .containsExactlyInAnyOrderElementsOf(topicNames);
        return byTopic;
    }

    private JsonNode payload(Map<String, ConsumerRecord<String, String>> byTopic, String topic) {
        try {
            return JSON.readTree(byTopic.get(topic).value());
        } catch (com.fasterxml.jackson.core.JacksonException exception) {
            throw new AssertionError("Record on " + topic + " is not valid JSON", exception);
        }
    }
}
