package dev.iamkavindu.draftwell.identity.internal;

import dev.iamkavindu.draftwell.identity.IdentityApi;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class PageController {

    record Provider(String id, String name) {}

    private final IdentityApi identity;
    private final ObjectProvider<ClientRegistrationRepository> registrations;

    PageController(IdentityApi identity, ObjectProvider<ClientRegistrationRepository> registrations) {
        this.identity = identity;
        this.registrations = registrations;
    }

    @GetMapping("/")
    String home(Model model) {
        return identity.currentAccount()
                .map(account -> {
                    model.addAttribute("account", account);
                    return "home";
                })
                .orElse("redirect:/login");
    }

    @GetMapping("/login")
    String login(Model model) {
        List<Provider> providers = new ArrayList<>();
        if (registrations.getIfAvailable() instanceof Iterable<?> all) {
            for (Object registration : all) {
                ClientRegistration client = (ClientRegistration) registration;
                providers.add(new Provider(client.getRegistrationId(), client.getClientName()));
            }
        }
        model.addAttribute("providers", providers);
        return "login";
    }
}
