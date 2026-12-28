package dev.iamkavindu.draftwell.identity;

import java.util.Optional;
import java.util.UUID;

/** Public API of the identity module: who is signed in, and which site they own or a key names. */
public interface IdentityApi {

    /** The signed-in account for the current request, or empty if nobody is signed in. */
    Optional<Account> currentAccount();

    /** The signed-in writer's site. For code that only runs for a signed-in writer. */
    default UUID currentSiteId() {
        return currentAccount()
                .orElseThrow(() -> new IllegalStateException("No signed-in writer"))
                .siteId();
    }

    /** The site with this public key, or empty if there is none. Needs nobody to be signed in. */
    Optional<UUID> siteIdOf(String siteKey);

    /**
     * The signed-in writer and their site. Exposes no provider or security types.
     *
     * @param siteId the id of the writer's site
     * @param siteKey the public key of the writer's site
     */
    record Account(UUID siteId, String siteKey) {}
}
