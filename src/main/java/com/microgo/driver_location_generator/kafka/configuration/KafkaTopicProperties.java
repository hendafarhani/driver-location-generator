package com.microgo.driver_location_generator.kafka.configuration;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Topic names, bound from the fleet-wide microgo.topics.* keys defined once in
 * centralized-config/application.properties.
 *
 * <p>Field names follow the topic string rather than local wording, so
 * driver.zone.entered binds to driverZoneEntered - not driverEnteredZone, which
 * is what this service used to call it. Those mismatches are the reason for the
 * rename: a key whose name disagrees with its topic is how one channel ended up
 * known by several names across the fleet.
 *
 * <p>The prefix covers every topic in the fleet, not only the ones below.
 * Keys with no matching field are ignored by the binder.
 *
 * <p>Every field is mandatory. The producer-side topics are read lazily at
 * send time, where a missing key would otherwise surface as a null topic name
 * on the first publish - possibly hours after startup. Validation moves that
 * failure to startup, matching the fail-fast contract of
 * {@link com.microgo.driver_location_generator.config.DriverLocationGeneratorProperties}.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "microgo.topics")
public class KafkaTopicProperties {
    @NotBlank
    private String driverGenerated;

    @NotBlank
    private String driverLocationUpdated;

    @NotBlank
    private String driverZoneEntered;

    @NotBlank
    private String driverReachedPickup;

    @NotBlank
    private String driverReachedDestination;

    @NotBlank
    private String driverAvailable;

    @NotBlank
    private String driverCommandReposition;

    @NotBlank
    private String driverCommandMoveToPickup;

    @NotBlank
    private String driverCommandStartTrip;

    @NotBlank
    private String driverCommandStop;
}
