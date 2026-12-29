package dev.iamkavindu.draftwell.media.internal;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3-compatible storage. Every setting is required.
 *
 * @param endpoint the S3 API
 * @param publicUrl where anyone can load the bucket's objects, without a slash at the end
 */
@ConfigurationProperties("draftwell.media")
record MediaSettings(URI endpoint, String bucket, String accessKey, String secretKey, String publicUrl) {

    MediaSettings {
        require("endpoint", endpoint == null ? null : endpoint.toString());
        require("bucket", bucket);
        require("access-key", accessKey);
        require("secret-key", secretKey);
        require("public-url", publicUrl);
        // The sanitizer drops any other address, and images would silently disappear from posts.
        if (!publicUrl.matches("https?://.+")) {
            throw new IllegalArgumentException("draftwell.media.public-url must start with http:// or https://");
        }
        publicUrl = publicUrl.replaceAll("/+$", "");
    }

    private static void require(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("draftwell.media." + name
                    + " is not set. The 'local' profile sets it. The 'prod' profile reads it from DRAFTWELL_MEDIA_"
                    + name.toUpperCase().replace('-', '_') + ".");
        }
    }

    /** The settings are logged when binding fails. The keys must not be. */
    @Override
    public String toString() {
        return "MediaSettings[endpoint=" + endpoint + ", bucket=" + bucket + ", publicUrl=" + publicUrl + "]";
    }
}
