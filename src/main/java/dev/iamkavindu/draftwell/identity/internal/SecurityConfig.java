package dev.iamkavindu.draftwell.identity.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.web.SecurityFilterChain;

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

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      SignInOAuth2UserService oauth2UserService,
      SignInOidcUserService oidcUserService)
      throws Exception {
    http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers(PathRequest.toStaticResources().atCommonLocations())
                .permitAll()
                // /error and /favicon.ico must be public. Otherwise an anonymous request for
                // either is saved as the page to return to, and sign-in lands on an error page.
                .requestMatchers(
                    "/login",
                    "/error",
                    "/favicon.ico",
                    "/shadleaf/**",
                    "/webjars/**",
                    "/actuator/health")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2Login(login ->
            login
                .loginPage("/login")
                .failureUrl("/login?error")
                .userInfoEndpoint(userInfo ->
                    userInfo.userService(oauth2UserService).oidcUserService(oidcUserService)))
        // POST /logout with CSRF (the default). Ends only this application's session.
        .logout(logout -> logout.logoutSuccessUrl("/login?logout"));
    return http.build();
  }
}
