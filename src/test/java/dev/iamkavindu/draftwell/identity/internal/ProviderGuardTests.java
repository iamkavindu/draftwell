package dev.iamkavindu.draftwell.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

class ProviderGuardTests {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(ProviderGuard.class);

    @Test
    void startupFailsWithoutAnyProvider() {
        runner.run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("No sign-in provider is registered"));
    }

    @Test
    void startupSucceedsWithAProvider() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("keycloak")
                .clientId("id")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/callback")
                .authorizationUri("http://localhost/auth")
                .tokenUri("http://localhost/token")
                .build();

        runner.withBean(
                        InMemoryClientRegistrationRepository.class,
                        () -> new InMemoryClientRegistrationRepository(registration))
                .run(context -> assertThat(context).hasNotFailed());
    }
}
