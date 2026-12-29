package dev.iamkavindu.draftwell.media;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Public API of the media module: where a site's images can be loaded from. */
public interface MediaApi {

    /**
     * The public address of each image that belongs to the site. Any other id is left out, whether it
     * is unknown or another site's.
     */
    Map<UUID, String> addresses(UUID siteId, Collection<UUID> ids);
}
