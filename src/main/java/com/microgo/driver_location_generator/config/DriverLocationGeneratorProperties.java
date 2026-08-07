package com.microgo.driver_location_generator.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Map;

/**
 * Every value is mandatory and must come from external configuration
 * (centralized-config). There are deliberately no Java defaults: a missing or
 * unreachable config source must fail startup instead of silently running the
 * simulation on hardcoded values. Fields are wrapper types because Bean
 * Validation cannot detect an unbound primitive ({@code @NotNull} never fires
 * on {@code double}/{@code long}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "driver-location-generator")
public class DriverLocationGeneratorProperties {

    @NotNull
    @Positive
    private Long movementIntervalMs;

    @NotNull
    @Positive
    private Double idleStepMeters;

    @NotNull
    @Positive
    private Double repositionStepMeters;

    @NotNull
    @Positive
    private Double pickupStepMeters;

    @NotNull
    @Positive
    private Double tripStepMeters;

    @NotNull
    @Positive
    private Double arrivalThresholdMeters;

    @NotNull
    @Valid
    private Redis redis;

    @NotEmpty
    private Map<ScenarioKey, @NotNull @Valid ScenarioConfig> scenarios;

    @Getter
    @Setter
    public static class Redis {
        @NotBlank
        private String geoKey;

        @NotBlank
        private String stateKeyPrefix;

        @NotBlank
        private String zoneKeyPrefix;
    }

    @Getter
    @Setter
    public static class ScenarioConfig {
        @NotNull
        private Double centerLatitude;

        @NotNull
        private Double centerLongitude;

        @NotNull
        @Positive
        private Double spreadKm;

        @NotNull
        private Double demandBiasLatitude;

        @NotNull
        private Double demandBiasLongitude;

        @NotNull
        @Positive
        private Double trafficMultiplier;
    }

    public enum ScenarioKey {
        CONCERT_RAIN,
        AIRPORT_RUSH
    }
}
