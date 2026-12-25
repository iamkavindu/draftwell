package dev.iamkavindu.draftwell.identity.internal;

import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;

/** Plain OAuth2 sign-in (GitHub). */
@Component
class SignInOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final DefaultOAuth2UserService delegate;
    private final SignInService signInService;

    SignInOAuth2UserService(DefaultOAuth2UserService delegate, SignInService signInService) {
        this.delegate = delegate;
        this.signInService = signInService;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User user = delegate.loadUser(request);
        signInService.signIn(
                request.getClientRegistration().getRegistrationId(), user.getName(), user.getAttribute("email"));
        return user;
    }
}
