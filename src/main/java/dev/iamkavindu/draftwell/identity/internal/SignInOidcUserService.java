package dev.iamkavindu.draftwell.identity.internal;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

/** OpenID Connect sign-in (Keycloak). Spring Security never calls the OAuth2 service for it. */
@Component
class SignInOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate;
    private final SignInService signInService;

    SignInOidcUserService(OidcUserService delegate, SignInService signInService) {
        this.delegate = delegate;
        this.signInService = signInService;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) throws OAuth2AuthenticationException {
        OidcUser user = delegate.loadUser(request);
        signInService.signIn(request.getClientRegistration().getRegistrationId(), user.getName(), user.getEmail());
        return user;
    }
}
