package dev.iamkavindu.draftwell.media.internal;

import dev.iamkavindu.draftwell.identity.IdentityApi;
import dev.iamkavindu.draftwell.media.MediaApi;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class MediaService implements MediaApi {

    private final MediaRepository repository;
    private final ImageCleaner cleaner;
    private final ImageStorage storage;
    private final IdentityApi identity;

    MediaService(MediaRepository repository, ImageCleaner cleaner, ImageStorage storage, IdentityApi identity) {
        this.repository = repository;
        this.cleaner = cleaner;
        this.storage = storage;
        this.identity = identity;
    }

    /**
     * Stores the picture for the signed-in writer's site. Not transactional: no database connection is
     * held during the upload. The file goes first, so a row never points to nothing.
     *
     * @throws RefusedImageException the file cannot be used
     * @throws software.amazon.awssdk.core.exception.SdkException the storage failed
     */
    UUID add(byte[] file) {
        UUID siteId = identity.currentSiteId();
        ImageCleaner.Cleaned image = cleaner.clean(file);
        Media media = Media.of(siteId, image.contentType(), Instant.now());
        storage.put(media.key(), image.contentType(), image.content());
        repository.save(media);
        return media.getId();
    }

    @Override
    public Map<UUID, String> addresses(UUID siteId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return repository.findBySiteIdAndIdIn(siteId, ids).stream()
                .collect(Collectors.toMap(Media::getId, media -> storage.address(media.key())));
    }
}
