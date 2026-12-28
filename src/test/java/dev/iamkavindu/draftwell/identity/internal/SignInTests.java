package dev.iamkavindu.draftwell.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.iamkavindu.draftwell.TestcontainersConfiguration;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Sign-in tests. They call the same user services the security filter chain is configured with, so
 * a rejection is real. Only the calls to GitHub and Keycloak are replaced.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SignInTests {

    // Allowed in src/test/resources/config/application.properties
    private static final String GITHUB_1 = "1001";
    private static final String GITHUB_2 = "1002";
    private static final String KEYCLOAK_1 = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final String KEYCLOAK_2 = "aaaaaaaa-0000-0000-0000-000000000002";
    // Not allowed anywhere
    private static final String GITHUB_OUTSIDER = "9999";
    private static final String KEYCLOAK_OUTSIDER = "bbbbbbbb-0000-0000-0000-000000000009";

    @Autowired
    MockMvc mvc;

    @Autowired
    SignInOAuth2UserService oauth2UserService;

    @Autowired
    SignInOidcUserService oidcUserService;

    @Autowired
    ClientRegistrationRepository registrations;

    @Autowired
    AppUserRepository users;

    @Autowired
    SiteRepository sites;

    @MockitoBean
    DefaultOAuth2UserService oauth2Delegate;

    @MockitoBean
    OidcUserService oidcDelegate;

    @BeforeEach
    void clean() {
        sites.deleteAll();
        users.deleteAll();
    }

    // --- helpers -------------------------------------------------------------------------------

    private OAuth2AccessToken accessToken() {
        return new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "token",
                Instant.now(),
                Instant.now().plusSeconds(3600));
    }

    /** Signs in through the configured user service of the given provider. */
    private void signIn(String provider, String subject) {
        ClientRegistration registration = registrations.findByRegistrationId(provider);
        if (provider.equals("github")) {
            when(oauth2Delegate.loadUser(any()))
                    .thenReturn(new DefaultOAuth2User(
                            AuthorityUtils.createAuthorityList("ROLE_USER"),
                            Map.of("id", subject, "login", "octo"),
                            "id"));
            oauth2UserService.loadUser(new OAuth2UserRequest(registration, accessToken()));
        } else {
            OidcIdToken idToken = OidcIdToken.withTokenValue("id-token")
                    .subject(subject)
                    .claim("email", subject + "@example.com")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(3600))
                    .build();
            when(oidcDelegate.loadUser(any()))
                    .thenReturn(new DefaultOidcUser(AuthorityUtils.createAuthorityList("ROLE_USER"), idToken, "sub"));
            oidcUserService.loadUser(new OidcUserRequest(registration, accessToken(), idToken));
        }
    }

    private String siteKeyOf(String provider, String subject) {
        AppUser user = users.findByProviderAndSubject(provider, subject).orElseThrow();
        return sites.findByOwnerId(user.getId()).orElseThrow().getSiteKey();
    }

    /** A MockMvc request post-processor that is already signed in as the given account. */
    private org.springframework.test.web.servlet.request.RequestPostProcessor signedInAs(
            String provider, String subject) {
        ClientRegistration registration = registrations.findByRegistrationId(provider);
        if (provider.equals("github")) {
            return oauth2Login()
                    .clientRegistration(registration)
                    .oauth2User(new DefaultOAuth2User(
                            AuthorityUtils.createAuthorityList("ROLE_USER"), Map.of("id", subject), "id"));
        }
        return oidcLogin().clientRegistration(registration).idToken(token -> token.subject(subject));
    }

    // --- anonymous and pages -------------------------------------------------------------------

    @Test
    void anonymousRequestToHomeRedirectsToSignIn() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    @Test
    void signInPageIsPublicAndListsEveryRegisteredProvider() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/oauth2/authorization/github")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/oauth2/authorization/keycloak")));
    }

    @Test
    void signInPageTellsARefusedAccountFromAFailedSignIn() throws Exception {
        assertThat(signInPage("/login?denied"))
                .contains("not allowed to sign in")
                .doesNotContain("did not work");
        assertThat(signInPage("/login?error")).contains("did not work").doesNotContain("not allowed");
    }

    private String signInPage(String url) throws Exception {
        return mvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"github", "keycloak"})
    void aRefusedAccountIsSentToTheRefusalMessage(String provider) throws Exception {
        var refusal =
                catchThrowableOfType(OAuth2AuthenticationException.class, () -> signIn(provider, GITHUB_OUTSIDER));
        var response = new MockHttpServletResponse();

        SecurityConfig.signInFailureHandler().onAuthenticationFailure(new MockHttpServletRequest(), response, refusal);

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?denied");
    }

    @Test
    void anExpiredSignInIsNotReportedAsARefusal() throws Exception {
        mvc.perform(get("/login/oauth2/code/github").param("code", "x").param("state", "unknown"))
                .andExpect(redirectedUrl("/login?error"));
    }

    /** Cancelling at the provider comes back as access_denied. Nobody was refused here. */
    @Test
    void cancellingAtTheProviderIsNotReportedAsARefusal() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String providerUrl = mvc.perform(get("/oauth2/authorization/github").session(session))
                .andReturn()
                .getResponse()
                .getRedirectedUrl();
        String state = UriComponentsBuilder.fromUriString(providerUrl)
                .build()
                .getQueryParams()
                .getFirst("state");

        mvc.perform(get("/login/oauth2/code/github")
                        .session(session)
                        .param("error", "access_denied")
                        .param("state", URLDecoder.decode(state, StandardCharsets.UTF_8)))
                .andExpect(redirectedUrl("/login?error"));
    }

    /** Anonymous /error or /favicon.ico must not be saved as the post-sign-in destination. */
    @ParameterizedTest
    @ValueSource(strings = {"/error", "/favicon.ico"})
    void errorAndFaviconAreNotSavedAsSignInDestination(String path) throws Exception {
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get(path).session(session))
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl())
                        .as("%s must not redirect to sign-in", path)
                        .isNull());
        mvc.perform(get("/").session(session)).andExpect(redirectedUrl("/login"));

        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST"))
                .as("saved request after %s then /", path)
                .isNotNull()
                .extracting(Object::toString)
                .asString()
                .doesNotContain(path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/js/editor.js", "/webjars/htmx.org/dist/htmx.min.js"})
    void browsersMayKeepStaticFiles(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // --- allowlist, per provider ---------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"github", "keycloak"})
    void allowedSubjectCreatesOneUserAndOneSiteAlsoOnSecondSignIn(String provider) {
        String subject = provider.equals("github") ? GITHUB_1 : KEYCLOAK_1;

        signIn(provider, subject);
        assertThat(users.count()).isEqualTo(1);
        assertThat(sites.count()).isEqualTo(1);
        String firstKey = siteKeyOf(provider, subject);

        signIn(provider, subject);
        assertThat(users.count()).isEqualTo(1);
        assertThat(sites.count()).isEqualTo(1);
        assertThat(siteKeyOf(provider, subject)).isEqualTo(firstKey);
    }

    @ParameterizedTest
    @ValueSource(strings = {"github", "keycloak"})
    void disallowedSubjectIsRejectedAndCreatesNothing(String provider) {
        String subject = provider.equals("github") ? GITHUB_OUTSIDER : KEYCLOAK_OUTSIDER;

        assertThatThrownBy(() -> signIn(provider, subject)).isInstanceOf(OAuth2AuthenticationException.class);

        assertThat(users.count()).isZero();
        assertThat(sites.count()).isZero();
    }

    @Test
    void subjectAllowedForOneProviderIsRejectedForTheOther() {
        assertThatThrownBy(() -> signIn("keycloak", GITHUB_1)).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> signIn("github", KEYCLOAK_1)).isInstanceOf(OAuth2AuthenticationException.class);

        assertThat(users.count()).isZero();
        assertThat(sites.count()).isZero();
    }

    @Test
    void emptyOrMissingListAllowsNobody() {
        assertThat(new AllowedSubjects(Map.of("github", List.of())).isAllowed("github", GITHUB_1))
                .isFalse();
        assertThat(new AllowedSubjects(Map.of()).isAllowed("github", GITHUB_1)).isFalse();
        assertThat(new AllowedSubjects(null).isAllowed("keycloak", KEYCLOAK_1)).isFalse();
    }

    // --- each user sees only their own site key -----------------------------------------------

    @Test
    void eachUserSeesOnlyTheirOwnSiteKey() throws Exception {
        signIn("github", GITHUB_1);
        signIn("github", GITHUB_2);
        signIn("keycloak", KEYCLOAK_1);
        signIn("keycloak", KEYCLOAK_2);

        List<String[]> accounts = List.of(
                new String[] {"github", GITHUB_1},
                new String[] {"github", GITHUB_2},
                new String[] {"keycloak", KEYCLOAK_1},
                new String[] {"keycloak", KEYCLOAK_2});

        for (String[] account : accounts) {
            String body = mvc.perform(get("/").with(signedInAs(account[0], account[1])))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            String own = siteKeyOf(account[0], account[1]);

            assertThat(body).contains(own);
            for (String[] other : accounts) {
                if (other != account) {
                    assertThat(body).doesNotContain(siteKeyOf(other[0], other[1]));
                }
            }
        }
    }

    // --- sign-out ------------------------------------------------------------------------------

    @Test
    void signOutWithoutCsrfTokenIsRefused() throws Exception {
        signIn("github", GITHUB_1);

        mvc.perform(post("/logout").with(signedInAs("github", GITHUB_1))).andExpect(status().isForbidden());
    }

    @Test
    void signOutWithCsrfTokenEndsTheSession() throws Exception {
        signIn("github", GITHUB_1);

        mvc.perform(post("/logout").with(signedInAs("github", GITHUB_1)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
    }
}
