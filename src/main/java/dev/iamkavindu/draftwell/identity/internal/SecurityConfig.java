package dev.iamkavindu.draftwell.identity.internal;

import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.DelegatingAuthenticationEntryPoint;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.util.matcher.RequestHeaderRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(AllowedSubjects.class)
class SecurityConfig {

    /** Fetches the GitHub profile. Wrapped by {@link SignInOAuth2UserService}. */
    @Bean
    DefaultOAuth2UserService oauth2UserDelegate() {
        return new DefaultOAuth2UserService();
    }

    /** Validates the Keycloak ID token. Wrapped by {@link SignInOidcUserService}. */
    @Bean
    OidcUserService oidcUserDelegate() {
        return new OidcUserService();
    }

    /**
     * A signed-out htmx request gets 401. A redirect would be followed by the browser and the sign-in
     * page would come back as a 200 that looks like a successful save. Every other request, whatever
     * its Accept header, redirects to sign-in. This replaces the default entry point, because Spring
     * Security uses the first one registered for requests that match none.
     */
    private static AuthenticationEntryPoint entryPoint() {
        return DelegatingAuthenticationEntryPoint.builder()
                .addEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        new RequestHeaderRequestMatcher("HX-Request"))
                .defaultEntryPoint(new LoginUrlAuthenticationEntryPoint("/login"))
                .build();
    }

    /**
     * A signed-out browser has no session, so it has no CSRF token either, and the CSRF check refuses
     * the request before it is ever treated as signed out. A refusal with nobody signed in means
     * "sign in": the same answer as for any other signed-out request. Someone who is signed in and
     * sends no valid token gets 403.
     */
    private static AccessDeniedHandler accessDeniedHandler(AuthenticationEntryPoint entryPoint) {
        AccessDeniedHandler forbidden = new AccessDeniedHandlerImpl();
        AuthenticationTrustResolver trust = new AuthenticationTrustResolverImpl();
        return (request, response, denied) -> {
            Authentication who = SecurityContextHolder.getContext().getAuthentication();
            if (who == null || trust.isAnonymous(who)) {
                entryPoint.commence(
                        request, response, new InsufficientAuthenticationException("Sign in required", denied));
            } else {
                forbidden.handle(request, response, denied);
            }
        };
    }

    /**
     * A refused account and a sign-in that went wrong, such as an expired attempt or an unreachable
     * provider, get different messages on the sign-in page.
     */
    static AuthenticationFailureHandler signInFailureHandler() {
        AuthenticationFailureHandler refused = new SimpleUrlAuthenticationFailureHandler("/login?denied");
        AuthenticationFailureHandler failed = new SimpleUrlAuthenticationFailureHandler("/login?error");
        return (request, response, exception) -> {
            boolean notAllowed = exception instanceof OAuth2AuthenticationException oauth2
                    && SignInService.NOT_ALLOWED.equals(oauth2.getError().getErrorCode());
            (notAllowed ? refused : failed).onAuthenticationFailure(request, response, exception);
        };
    }

    /**
     * The public API: anyone may read, from any origin, and cookies are ignored. Everything else
     * under its path is refused. CORS is set here and not as a bean, which could also reach the
     * writer's pages.
     */
    @Bean
    @Order(1)
    SecurityFilterChain publicApiFilterChain(HttpSecurity http) throws Exception {
        CorsConfiguration anyOrigin = new CorsConfiguration();
        anyOrigin.setAllowedMethods(List.of("GET", "HEAD"));
        anyOrigin.applyPermitDefaultValues();
        http.securityMatcher("/api/v1/**")
                .cors(cors -> cors.configurationSource(request -> anyOrigin))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.requestMatchers(HttpMethod.GET)
                        .permitAll()
                        .requestMatchers(HttpMethod.HEAD)
                        .permitAll()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, SignInOAuth2UserService oauth2UserService, SignInOidcUserService oidcUserService)
            throws Exception {
        http.exceptionHandling(exceptions -> {
                    AuthenticationEntryPoint entryPoint = entryPoint();
                    exceptions
                            .authenticationEntryPoint(entryPoint)
                            .accessDeniedHandler(accessDeniedHandler(entryPoint));
                })
                .authorizeHttpRequests(requests -> requests.requestMatchers(
                                PathRequest.toStaticResources().atCommonLocations())
                        .permitAll()
                        // /error and /favicon.ico must be public. Otherwise an anonymous request for
                        // either is saved as the page to return to, and sign-in lands on an error page.
                        .requestMatchers(
                                "/login", "/error", "/favicon.ico", "/shadleaf/**", "/webjars/**", "/actuator/health")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2Login(login -> login.loginPage("/login")
                        .failureHandler(signInFailureHandler())
                        .userInfoEndpoint(userInfo ->
                                userInfo.userService(oauth2UserService).oidcUserService(oidcUserService)))
                // POST /logout with CSRF (the default). Ends only this application's session.
                .logout(logout -> logout.logoutSuccessUrl("/login?logout"));
        return http.build();
    }
}
