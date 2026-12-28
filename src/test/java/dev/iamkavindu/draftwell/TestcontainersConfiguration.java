package dev.iamkavindu.draftwell;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    /** As in compose.yaml. */
    @Bean
    GenericContainer<?> seaweedfsContainer() {
        return new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.59"))
                .withCommand("server", "-dir=/data", "-s3", "-s3.config=/etc/seaweedfs/s3.json")
                .withCopyFileToContainer(MountableFile.forHostPath("seaweedfs/s3.json", 0644), "/etc/seaweedfs/s3.json")
                .withExposedPorts(8333)
                // Signed out, the list of buckets is refused.
                .waitingFor(Wait.forHttp("/").forPort(8333).forStatusCode(403));
    }

    @Bean
    DynamicPropertyRegistrar mediaProperties(GenericContainer<?> seaweedfsContainer) {
        return registry -> {
            String endpoint = "http://" + seaweedfsContainer.getHost() + ":" + seaweedfsContainer.getMappedPort(8333);
            registry.add("draftwell.media.endpoint", () -> endpoint);
            registry.add("draftwell.media.public-url", () -> endpoint + "/draftwell-media/");
            registry.add("draftwell.media.bucket", () -> "draftwell-media");
            registry.add("draftwell.media.access-key", () -> "draftwell");
            registry.add("draftwell.media.secret-key", () -> "local-only-secret");
        };
    }
}
