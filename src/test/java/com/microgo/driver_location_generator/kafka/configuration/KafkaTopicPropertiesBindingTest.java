package com.microgo.driver_location_generator.kafka.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves every topic name is mandatory at startup. The producer-side topics
 * are only read at send time, so without validation a missing microgo.topics.*
 * key would surface as a null topic name on the first publish instead of a
 * clear binding error at startup.
 */
class KafkaTopicPropertiesBindingTest {

    private static final String[] COMPLETE_PROPERTIES = {
            "microgo.topics.driver-generated=driver.generated",
            "microgo.topics.driver-location-updated=driver.location.updated",
            "microgo.topics.driver-zone-entered=driver.zone.entered",
            "microgo.topics.driver-reached-pickup=driver.reached.pickup",
            "microgo.topics.driver-reached-destination=driver.reached.destination",
            "microgo.topics.driver-available=driver.available",
            "microgo.topics.driver-command-reposition=driver.command.reposition",
            "microgo.topics.driver-command-move-to-pickup=driver.command.move-to-pickup",
            "microgo.topics.driver-command-start-trip=driver.command.start-trip",
            "microgo.topics.driver-command-stop=driver.command.stop"
    };

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesHost.class);

    @Test
    void bindsWhenEveryTopicIsPresent() {
        contextRunner.withPropertyValues(COMPLETE_PROPERTIES).run(context -> {
            assertThat(context).hasNotFailed();
            KafkaTopicProperties topics = context.getBean(KafkaTopicProperties.class);
            assertThat(topics.getDriverLocationUpdated()).isEqualTo("driver.location.updated");
            assertThat(topics.getDriverCommandStop()).isEqualTo("driver.command.stop");
        });
    }

    @Test
    void failsStartupWhenConfigurationIsAbsent() {
        contextRunner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsStartupWhenSingleTopicIsMissing() {
        contextRunner
                .withPropertyValues(allExcept("microgo.topics.driver-reached-pickup"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(stackTraceOf(context.getStartupFailure()))
                            .contains("driverReachedPickup");
                });
    }

    @Test
    void failsStartupWhenTopicIsBlank() {
        contextRunner
                .withPropertyValues(COMPLETE_PROPERTIES)
                .withPropertyValues("microgo.topics.driver-available=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(stackTraceOf(context.getStartupFailure()))
                            .contains("driverAvailable");
                });
    }

    @Test
    void ignoresFleetTopicsWithNoMatchingField() {
        contextRunner
                .withPropertyValues(COMPLETE_PROPERTIES)
                .withPropertyValues("microgo.topics.ride-cancelled=ride.cancelled")
                .run(context -> assertThat(context).hasNotFailed());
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
    @EnableConfigurationProperties(KafkaTopicProperties.class)
    static class PropertiesHost {
    }
}
