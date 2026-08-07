package com.microgo.driver_location_generator.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the binding validation is live: a validator is on the classpath and
 * the constraints actually reject incomplete configuration. This test would
 * have caught both an inert {@code @NotNull} on a primitive field and a
 * missing spring-boot-starter-validation dependency.
 */
class DriverLocationGeneratorPropertiesBindingTest {

    private static final String[] COMPLETE_PROPERTIES = {
            "driver-location-generator.movement-interval-ms=5000",
            "driver-location-generator.idle-step-meters=120",
            "driver-location-generator.reposition-step-meters=260",
            "driver-location-generator.pickup-step-meters=340",
            "driver-location-generator.trip-step-meters=420",
            "driver-location-generator.arrival-threshold-meters=35",
            "driver-location-generator.redis.geo-key=vehicle_location",
            "driver-location-generator.redis.state-key-prefix=driver:geo-state:",
            "driver-location-generator.redis.zone-key-prefix=driver:zone:",
            "driver-location-generator.scenarios.CONCERT_RAIN.center-latitude=51.5560",
            "driver-location-generator.scenarios.CONCERT_RAIN.center-longitude=-0.2796",
            "driver-location-generator.scenarios.CONCERT_RAIN.spread-km=4.0",
            "driver-location-generator.scenarios.CONCERT_RAIN.demand-bias-latitude=51.5560",
            "driver-location-generator.scenarios.CONCERT_RAIN.demand-bias-longitude=-0.2796",
            "driver-location-generator.scenarios.CONCERT_RAIN.traffic-multiplier=0.78"
    };

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesHost.class);

    @Test
    void bindsWhenEveryPropertyIsPresent() {
        contextRunner.withPropertyValues(COMPLETE_PROPERTIES).run(context -> {
            assertThat(context).hasNotFailed();
            DriverLocationGeneratorProperties properties =
                    context.getBean(DriverLocationGeneratorProperties.class);
            assertThat(properties.getMovementIntervalMs()).isEqualTo(5_000L);
            assertThat(properties.getTripStepMeters()).isEqualTo(420.0);
            assertThat(properties.getRedis().getGeoKey()).isEqualTo("vehicle_location");
            assertThat(properties.getScenarios())
                    .containsKey(DriverLocationGeneratorProperties.ScenarioKey.CONCERT_RAIN);
            assertThat(properties.getScenarios()
                    .get(DriverLocationGeneratorProperties.ScenarioKey.CONCERT_RAIN)
                    .getTrafficMultiplier()).isEqualTo(0.78);
        });
    }

    @Test
    void failsStartupWhenConfigurationIsAbsent() {
        contextRunner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsStartupWhenSingleNumericValueIsMissing() {
        contextRunner
                .withPropertyValues(allExcept("driver-location-generator.movement-interval-ms"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(stackTraceOf(context.getStartupFailure()))
                            .contains("movementIntervalMs");
                });
    }

    @Test
    void failsStartupWhenNestedRedisKeyIsBlank() {
        contextRunner
                .withPropertyValues(COMPLETE_PROPERTIES)
                .withPropertyValues("driver-location-generator.redis.geo-key=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(stackTraceOf(context.getStartupFailure()))
                            .contains("redis.geoKey");
                });
    }

    @Test
    void failsStartupWhenScenarioConfigIsIncomplete() {
        contextRunner
                .withPropertyValues(allExcept(
                        "driver-location-generator.scenarios.CONCERT_RAIN.traffic-multiplier"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(stackTraceOf(context.getStartupFailure()))
                            .contains("trafficMultiplier");
                });
    }

    private static String[] allExcept(String propertyKey) {
        return Arrays.stream(COMPLETE_PROPERTIES)
                .filter(property -> !property.startsWith(propertyKey + "="))
                .toArray(String[]::new);
    }

    private static String stackTraceOf(Throwable failure) {
        StringWriter stackTrace = new StringWriter();
        failure.printStackTrace(new PrintWriter(stackTrace));
        return stackTrace.toString();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(DriverLocationGeneratorProperties.class)
    static class PropertiesHost {
    }
}
