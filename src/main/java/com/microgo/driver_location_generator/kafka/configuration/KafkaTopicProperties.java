package com.microgo.driver_location_generator.kafka.configuration;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Topic names, bound from the fleet-wide microgo.topics.* keys defined once in
 * centralized-configuration/application.properties.
 *
 * <p>Field names follow the topic string rather than local wording, so
 * driver.zone.entered binds to driverZoneEntered - not driverEnteredZone, which
 * is what this service used to call it. Those mismatches are the reason for the
 * rename: a key whose name disagrees with its topic is how one channel ended up
 * known by several names across the fleet.
 *
 * <p>The prefix covers every topic in the fleet, not only the ones below.
 * Keys with no matching field are ignored by the binder.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "microgo.topics")
public class KafkaTopicProperties {
    private String driverGenerated;
    private String driverLocationUpdated;
    private String driverZoneEntered;
    private String driverReachedPickup;
    private String driverReachedDestination;
    private String driverAvailable;
    private String driverCommandReposition;
    private String driverCommandMoveToPickup;
    private String driverCommandStartTrip;
    private String driverCommandStop;
}
