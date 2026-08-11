package com.microgo.driver_location_generator.integration;

import com.microgo.driver_location_generator.domain.DriverGeoState;
import com.microgo.driver_location_generator.enums.DriverStatus;
import com.microgo.driver_location_generator.enums.LondonScenario;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * End-to-end coverage of the five command/event topics consumed by
 * DriverMovementCommandHandler: real broker, the service's own listener factories and
 * JSON deserializer, and the real movement engine writing to Redis and Postgres.
 */
class DriverMovementCommandKafkaIT extends KafkaIntegrationTestSupport {

    @Value("${microgo.topics.driver-command-reposition}")
    private String repositionTopic;

    @Value("${microgo.topics.driver-command-move-to-pickup}")
    private String moveToPickupTopic;

    @Value("${microgo.topics.driver-command-start-trip}")
    private String startTripTopic;

    @Value("${microgo.topics.driver-command-stop}")
    private String stopTopic;

    @Test
    void registersGeneratedDriverWithSeededStateAndPosition() {
        DriverGeoState state = registerDriver("cmd-it-generated", "DRV-CMD-IT-GENERATED");

        assertThat(state.getStatus()).isEqualTo(DriverStatus.IDLE);
        assertThat(state.isAvailable()).isTrue();
        assertThat(state.getScenario()).isEqualTo(LondonScenario.AIRPORT_RUSH);
        assertThat(state.getDriverDisplayId()).isEqualTo("DRV-CMD-IT-GENERATED");
        assertThat(state.getCurrentPosition()).isNotNull();
        assertThat(state.getCurrentZone()).isNotNull();
        assertThat(stateStore.readCurrentPosition("cmd-it-generated")).isNotNull();
        assertThat(stateStore.currentZone("cmd-it-generated")).isPresent();
    }

    @Test
    void repositionCommandRetargetsDriver() {
        registerDriver("cmd-it-reposition", "DRV-CMD-IT-REPOSITION");

        sendJson(repositionTopic, "cmd-it-reposition", Map.of(
                "driverId", "cmd-it-reposition",
                "targetLatitude", 51.5100,
                "targetLongitude", -0.1300));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("cmd-it-reposition").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.REPOSITIONING);
            assertThat(state.isAvailable()).isFalse();
            assertThat(state.getTargetPosition()).isNotNull();
            assertThat(state.getTargetPosition().getLatitude()).isEqualTo(51.5100);
            assertThat(state.getTargetPosition().getLongitude()).isEqualTo(-0.1300);
        });
    }

    @Test
    void moveToPickupCommandCommitsDriverToRide() {
        registerDriver("cmd-it-pickup", "DRV-CMD-IT-PICKUP");

        sendJson(moveToPickupTopic, "cmd-it-pickup", Map.of(
                "driverId", "cmd-it-pickup",
                "rideId", "ride-cmd-it-pickup",
                "pickupLatitude", 51.4995,
                "pickupLongitude", -0.1246));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("cmd-it-pickup").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.MOVING_TO_PICKUP);
            assertThat(state.getActiveRideId()).isEqualTo("ride-cmd-it-pickup");
            assertThat(state.isAvailable()).isFalse();
            assertThat(state.getPickupPosition()).isNotNull();
            assertThat(state.getPickupPosition().getLatitude()).isEqualTo(51.4995);
        });
    }

    @Test
    void startTripCommandPutsDriverOnTrip() {
        registerDriver("cmd-it-trip", "DRV-CMD-IT-TRIP");

        sendJson(startTripTopic, "cmd-it-trip", Map.of(
                "driverId", "cmd-it-trip",
                "rideId", "ride-cmd-it-trip",
                "destinationLatitude", 51.5033,
                "destinationLongitude", -0.1195));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("cmd-it-trip").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.ON_TRIP);
            assertThat(state.getActiveRideId()).isEqualTo("ride-cmd-it-trip");
            assertThat(state.getDropoffPosition()).isNotNull();
            assertThat(state.getDropoffPosition().getLongitude()).isEqualTo(-0.1195);
        });
    }

    @Test
    void stopCommandTakesDriverOffline() {
        registerDriver("cmd-it-stop", "DRV-CMD-IT-STOP");

        sendJson(stopTopic, "cmd-it-stop", Map.of("driverId", "cmd-it-stop"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            DriverGeoState state = stateStore.findByDriverId("cmd-it-stop").orElseThrow();
            assertThat(state.getStatus()).isEqualTo(DriverStatus.OFFLINE);
            assertThat(state.isAvailable()).isFalse();
            assertThat(state.getActiveRideId()).isNull();
            assertThat(state.getTargetPosition()).isNull();
        });
    }
}
