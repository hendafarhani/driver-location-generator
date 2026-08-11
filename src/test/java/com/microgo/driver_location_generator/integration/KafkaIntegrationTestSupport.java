package com.microgo.driver_location_generator.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microgo.driver_location_generator.domain.DriverGeoState;
import com.microgo.driver_location_generator.store.RedisGeoDriverStateStore;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Shared harness for Kafka integration tests: boots the full application against real
 * Kafka, Postgres and Redis containers, with every ${...} placeholder the listener
 * annotations and topic properties need supplied by src/test/resources/application.properties.
 *
 * <p>All subclasses reuse one Spring context and one set of containers. The test
 * producer publishes raw bytes so the service's own ErrorHandlingDeserializer and
 * Jackson deserializer are what decode each payload.
 */
@SpringBootTest(properties = {
        // Inlined so they reach the environment before spring-cloud-starter-bootstrap
        // processes bootstrap.properties' non-optional configserver: import.
        "spring.cloud.bootstrap.enabled=false",
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:configserver:",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
// A nested @TestConfiguration is only auto-detected on the concrete test class, not on
// an abstract superclass, so import it explicitly for every subclass.
@Import(KafkaIntegrationTestSupport.RawKafkaProducerTestConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class KafkaIntegrationTestSupport {

    // Singleton containers, deliberately NOT annotated with @Container: the JUnit
    // extension stops static containers after each test class, while the cached Spring
    // context (shared by every subclass) would keep pointing at the dead broker. The
    // static initializer only runs when Docker is present, because @Testcontainers
    // skips the class before it is ever instantiated; Ryuk reaps them at JVM exit.
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:latest"))
            .withExposedPorts(6379);

    static final KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka-native:3.8.0"));

    static {
        postgres.start();
        redis.start();
        kafka.start();
    }

    /** Same library the production deserializer uses; independent of the Spring context. */
    protected static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    protected KafkaTemplate<String, byte[]> rawKafkaTemplate;

    @Autowired
    protected RedisGeoDriverStateStore stateStore;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    @Value("${microgo.topics.driver-generated}")
    private String driverGeneratedTopic;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        registry.add("kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", postgres::getDriverClassName);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    /**
     * The consumers use the default latest offset reset, so a record sent before a
     * listener owns its partitions would be silently skipped. Every test waits until
     * all eight containers have an assignment.
     */
    @BeforeEach
    void awaitListenerAssignment() {
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                listenerRegistry.getListenerContainers().forEach(container ->
                        assertThat(container.getAssignedPartitions())
                                .as("partitions assigned to listener %s", container.getListenerId())
                                .isNotEmpty()));
    }

    protected void sendRaw(String topic, String key, byte[] payload) {
        try {
            rawKafkaTemplate.send(topic, key, payload).get(10, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new AssertionError("Failed to publish test record to " + topic, exception);
        }
    }

    protected void sendJson(String topic, String key, Object payload) {
        try {
            sendRaw(topic, key, JSON.writeValueAsBytes(payload));
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new AssertionError("Failed to serialize test payload for " + topic, exception);
        }
    }

    /** Seeds a driver through the real driver.generated consume path and waits for its state. */
    protected DriverGeoState registerDriver(String driverId, String displayId) {
        sendJson(driverGeneratedTopic, driverId, Map.of(
                "driverId", driverId,
                "driverDisplayId", displayId,
                "scenario", "AIRPORT_RUSH"));
        await().atMost(Duration.ofSeconds(20)).until(() -> stateStore.findByDriverId(driverId).isPresent());
        return stateStore.findByDriverId(driverId).orElseThrow();
    }

    @TestConfiguration
    static class RawKafkaProducerTestConfiguration {

        @Bean
        ProducerFactory<String, byte[]> testProducerFactory(
                @Value("${kafka.bootstrap-servers}") String bootstrapServers) {
            return new DefaultKafkaProducerFactory<>(Map.of(
                    ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                    ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                    ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class
            ));
        }

        @Bean
        KafkaTemplate<String, byte[]> testKafkaTemplate(ProducerFactory<String, byte[]> testProducerFactory) {
            return new KafkaTemplate<>(testProducerFactory);
        }
    }
}
