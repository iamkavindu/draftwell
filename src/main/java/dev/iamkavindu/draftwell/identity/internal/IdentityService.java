package dev.iamkavindu.draftwell.identity.internal;

import dev.iamkavindu.draftwell.identity.IdentityApi;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IdentityService implements IdentityApi {

    private final AppUserRepository users;
    private final SiteRepository sites;

    IdentityService(AppUserRepository users, SiteRepository sites) {
        this.users = users;
        this.sites = sites;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> currentAccount() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken token) || !token.isAuthenticated()) {
            return Optional.empty();
        }
        return users.findByProviderAndSubject(token.getAuthorizedClientRegistrationId(), token.getName())
                .flatMap(user ->
                        sites.findByOwnerId(user.getId()).map(site -> new Account(site.getId(), site.getSiteKey())));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> siteIdOf(String siteKey) {
        return sites.findBySiteKey(siteKey).map(Site::getId);
    }
}
