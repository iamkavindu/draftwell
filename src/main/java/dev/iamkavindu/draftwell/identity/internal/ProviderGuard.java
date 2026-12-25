package dev.iamkavindu.draftwell.identity.internal;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Component;

/**
 * Fails startup when no sign-in provider is registered, which means neither the {@code local} nor
 * the {@code prod} profile is active.
 */
@Component
class ProviderGuard {

    ProviderGuard(ObjectProvider<ClientRegistrationRepository> registrations) {
        if (registrations.getIfAvailable() == null) {
            throw new IllegalStateException(
                    "No sign-in provider is registered. Activate the 'local' (Keycloak) or 'prod' (GitHub)"
                            + " profile.");
        }
    }
}
