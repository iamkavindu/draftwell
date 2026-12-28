package dev.iamkavindu.draftwell.content.internal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** A signed-in writer: their site, and a request post-processor that signs requests in. */
public record Writer(UUID siteId, RequestPostProcessor signedIn) {

    public static void deleteAll(JdbcTemplate jdbc) {
        jdbc.update("delete from post");
        jdbc.update("delete from media");
        jdbc.update("delete from site");
        jdbc.update("delete from app_user");
    }

    public static Writer create(JdbcTemplate jdbc, ClientRegistrationRepository registrations, String subject) {
        UUID userId = UUID.randomUUID();
        UUID siteId = UUID.randomUUID();
        jdbc.update(
                "insert into app_user (id, provider, subject, email) values (?, 'github', ?, null)", userId, subject);
        jdbc.update("insert into site (id, owner_id, site_key) values (?, ?, ?)", siteId, userId, "key-" + subject);
        RequestPostProcessor signedIn = oauth2Login()
                .clientRegistration(registrations.findByRegistrationId("github"))
                .oauth2User(new DefaultOAuth2User(
                        AuthorityUtils.createAuthorityList("ROLE_USER"), Map.of("id", subject), "id"));
        return new Writer(siteId, signedIn);
    }
}
