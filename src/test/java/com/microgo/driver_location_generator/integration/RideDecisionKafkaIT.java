package com.microgo.driver_location_generator.integration;

import com.microgo.driver_location_generator.domain.DriverGeoState;
import com.microgo.driver_location_generator.enums.DriverStatus;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Covers the ride-decision topics consumed by RideDecisionListener, the blank-driverId
 * guard, and poison-pill resilience of the ErrorHandlingDeserializer wrapping.
 */
class RideDecisionKafkaIT extends KafkaIntegrationTestSupport {

    @Value("${microgo.topics.simulation-driver-accepted}")
    private String driverAcceptedTopic;

    @Value("${microgo.topics.simulation-driver-refused}")
    private String driverRefusedTopic;

    @Value("${microgo.topics.ride-cancelled}")
    private String rideCancelledTopic;

    @Value("${kafka.consumers.driver-refused.group-id}")
    private String driverRefusedGroupId;

    @Test
    void acceptedRideSendsDriverToPickup() {
        registerDriver("decision-it-accepted", "DRV-DECISION-IT-ACCEPTED");

        sendJson(driverAcceptedTopic, "decision-it-accepted", Map.of(
                "driverId", "decision-it-accepted",
                "rideId", "ride-decision-it-accepted",
                "pickupLatitude", 51.5145,
                "pickupLongitude", -0.0930));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("decision-it-accepted").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.MOVING_TO_PICKUP);
            assertThat(state.getActiveRideId()).isEqualTo("ride-decision-it-accepted");
            assertThat(state.isAvailable()).isFalse();
        });
    }

    @Test
    void refusedRideLeavesDriverAvailable() {
        registerDriver("decision-it-refused", "DRV-DECISION-IT-REFUSED");
        long consumedBefore = refusedGroupOffsetSum();

        sendJson(driverRefusedTopic, "decision-it-refused", Map.of(
                "driverId", "decision-it-refused",
                "rideId", "ride-decision-it-refused"));

        // The refusal is deliberately a no-op, so prove consumption via the group offset
        // and only then assert the state was left untouched.
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(refusedGroupOffsetSum()).isGreaterThan(consumedBefore));

        DriverGeoState state = stateStore.findByDriverId("decision-it-refused").orElseThrow();
        assertThat(state.getStatus()).isEqualTo(DriverStatus.IDLE);
        assertThat(state.isAvailable()).isTrue();
        assertThat(state.getActiveRideId()).isNull();
    }

    @Test
    void cancelledRideFreesTheServingDriver() {
        registerDriver("decision-it-cancelled", "DRV-DECISION-IT-CANCELLED");
        sendJson(driverAcceptedTopic, "decision-it-cancelled", Map.of(
                "driverId", "decision-it-cancelled",
                "rideId", "ride-decision-it-cancelled",
                "pickupLatitude", 51.5145,
                "pickupLongitude", -0.0930));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(stateStore.findByDriverId("decision-it-cancelled").orElseThrow().getActiveRideId())
                        .isEqualTo("ride-decision-it-cancelled"));

        sendJson(rideCancelledTopic, "decision-it-cancelled", Map.of(
                "driverId", "decision-it-cancelled",
                "rideId", "ride-decision-it-cancelled"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("decision-it-cancelled").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.IDLE);
            assertThat(state.isAvailable()).isTrue();
            assertThat(state.getActiveRideId()).isNull();
        });
    }

    @Test
    void acceptanceWithoutDriverIdIsIgnoredAndListenerStaysAlive() {
        registerDriver("decision-it-guard", "DRV-DECISION-IT-GUARD");

        sendJson(driverAcceptedTopic, null, Map.of(
                "rideId", "ride-decision-it-guard-broken",
                "pickupLatitude", 51.5145,
                "pickupLongitude", -0.0930));
        sendJson(driverAcceptedTopic, "decision-it-guard", Map.of(
                "driverId", "decision-it-guard",
                "rideId", "ride-decision-it-guard",
                "pickupLatitude", 51.5145,
                "pickupLongitude", -0.0930));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("decision-it-guard").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.MOVING_TO_PICKUP);
            assertThat(state.getActiveRideId()).isEqualTo("ride-decision-it-guard");
        });
    }

    @Test
    void poisonPillDoesNotStallTheListener() {
        registerDriver("decision-it-poison", "DRV-DECISION-IT-POISON");
        sendJson(driverAcceptedTopic, "decision-it-poison", Map.of(
                "driverId", "decision-it-poison",
                "rideId", "ride-decision-it-poison",
                "pickupLatitude", 51.5145,
                "pickupLongitude", -0.0930));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(stateStore.findByDriverId("decision-it-poison").orElseThrow().getActiveRideId())
                        .isEqualTo("ride-decision-it-poison"));

        sendRaw(rideCancelledTopic, "decision-it-poison", "{not valid json".getBytes(StandardCharsets.UTF_8));
        sendJson(rideCancelledTopic, "decision-it-poison", Map.of(
                "driverId", "decision-it-poison",
                "rideId", "ride-decision-it-poison"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("decision-it-poison").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.IDLE);
            assertThat(state.isAvailable()).isTrue();
        });
    }

    private long refusedGroupOffsetSum() {
        try (Admin admin = Admin.create(Map.<String, Object>of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers()))) {
            Map<TopicPartition, OffsetAndMetadata> offsets = admin
                    .listConsumerGroupOffsets(driverRefusedGroupId)
                    .partitionsToOffsetAndMetadata()
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
            return offsets.values().stream()
                    .filter(java.util.Objects::nonNull)
                    .mapToLong(OffsetAndMetadata::offset)
                    .sum();
        } catch (Exception exception) {
            throw new AssertionError("Failed to read committed offsets for " + driverRefusedGroupId, exception);
        }
    }
}
