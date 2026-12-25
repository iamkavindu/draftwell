package dev.iamkavindu.draftwell.identity.internal;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The single place that decides who may sign in. Both the OAuth2 and the OpenID Connect user
 * services call it, so the rule cannot differ between providers.
 */
@Service
class SignInService {

    /** Our own code. Providers send the standard {@code access_denied} when the person cancels. */
    static final String NOT_ALLOWED = "account_not_allowed";

    private final AllowedSubjects allowedSubjects;
    private final AppUserRepository users;
    private final SiteRepository sites;
    private final TransactionTemplate transaction;

    SignInService(
            AllowedSubjects allowedSubjects,
            AppUserRepository users,
            SiteRepository sites,
            TransactionTemplate transaction) {
        this.allowedSubjects = allowedSubjects;
        this.users = users;
        this.sites = sites;
        this.transaction = transaction;
    }

    /**
     * Checks the allowlist, then creates the user and their site on first sign-in.
     *
     * @throws OAuth2AuthenticationException if the subject is not allowed for the provider. Nothing
     *     is written in that case.
     */
    void signIn(String provider, String subject, String email) {
        if (!allowedSubjects.isAllowed(provider, subject)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(NOT_ALLOWED, "This account is not allowed to sign in.", null));
        }
        if (users.findByProviderAndSubject(provider, subject).isPresent()) {
            return;
        }
        try {
            transaction.executeWithoutResult(status -> create(provider, subject, email));
        } catch (DataIntegrityViolationException e) {
            // A concurrent first sign-in of the same account won the race. That is fine.
            if (users.findByProviderAndSubject(provider, subject).isEmpty()) {
                throw e;
            }
        }
    }

    private void create(String provider, String subject, String email) {
        AppUser user = users.save(new AppUser(provider, subject, email));
        sites.save(new Site(user.getId(), SiteKeys.generate()));
    }
}
