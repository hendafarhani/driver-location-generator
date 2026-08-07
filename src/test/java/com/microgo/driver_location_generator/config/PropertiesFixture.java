package com.microgo.driver_location_generator.config;

import java.util.EnumMap;

/**
 * Builds a fully populated {@link DriverLocationGeneratorProperties} for unit tests.
 *
 * Tests must not depend on the Java field initializers of the production class:
 * those defaults are scheduled for removal in favour of mandatory, validated
 * configuration. Every value a test needs is set explicitly here.
 */
public final class PropertiesFixture {

    private PropertiesFixture() {
    }

    public static DriverLocationGeneratorProperties fullyConfigured() {
        DriverLocationGeneratorProperties properties = new DriverLocationGeneratorProperties();
        properties.setMovementIntervalMs(5_000L);
        properties.setIdleStepMeters(120.0);
        properties.setRepositionStepMeters(260.0);
        properties.setPickupStepMeters(340.0);
        properties.setTripStepMeters(420.0);
        properties.setArrivalThresholdMeters(35.0);

        DriverLocationGeneratorProperties.Redis redis = new DriverLocationGeneratorProperties.Redis();
        redis.setGeoKey("vehicle_location");
        redis.setStateKeyPrefix("driver:geo-state:");
        redis.setZoneKeyPrefix("driver:zone:");
        properties.setRedis(redis);

        properties.setScenarios(new EnumMap<>(DriverLocationGeneratorProperties.ScenarioKey.class));
        return properties;
    }
}
