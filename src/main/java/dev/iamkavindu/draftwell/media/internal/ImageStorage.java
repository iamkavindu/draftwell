package dev.iamkavindu.draftwell.media.internal;

import java.time.Duration;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

/** The bucket: SeaweedFS locally, Cloudflare R2 in production. */
@Component
@EnableConfigurationProperties(MediaSettings.class)
class ImageStorage implements DisposableBean {

    private final MediaSettings settings;
    private final S3Client s3;

    ImageStorage(MediaSettings settings) {
        this.settings = settings;
        this.s3 = S3Client.builder()
                .endpointOverride(settings.endpoint())
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(settings.accessKey(), settings.secretKey())))
                // R2 refuses chunked uploads with 403.
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .chunkedEncodingEnabled(false)
                        .build())
                .overrideConfiguration(client -> client.apiCallTimeout(Duration.ofSeconds(20)))
                .build();
    }

    /**
     * @throws software.amazon.awssdk.core.exception.SdkException the storage failed or did not answer
     */
    void put(String key, String contentType, byte[] content) {
        s3.putObject(
                object -> object.bucket(settings.bucket())
                        .key(key)
                        .contentType(contentType)
                        // A key never gets other content.
                        .cacheControl("public, max-age=31536000, immutable"),
                RequestBody.fromBytes(content));
    }

    String address(String key) {
        return settings.publicUrl() + "/" + key;
    }

    @Override
    public void destroy() {
        s3.close();
    }
}
