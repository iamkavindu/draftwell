package dev.iamkavindu.draftwell.content.internal;

import io.github.wimdeblauwe.shadleaf.toast.Toast;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class PublishController {

    private final PublishingService publishing;

    PublishController(PublishingService publishing) {
        this.publishing = publishing;
    }

    @GetMapping("/posts/{id}/preview")
    String preview(@PathVariable UUID id, Model model) {
        return show(publishing.preview(id), null, Map.of(), model);
    }

    /** 409 edited since the preview, 422 cannot be published. Both show the preview again. */
    @PostMapping("/posts/{id}/publish")
    String publish(
            @PathVariable UUID id,
            @RequestParam long version,
            @RequestParam(defaultValue = "") String slug,
            Model model,
            HttpServletResponse response,
            RedirectAttributes redirect) {
        Map<String, String> errors = Map.of();
        try {
            publishing.publish(id, version, slug);
            redirect.addFlashAttribute("toasts", List.of(Toast.success("Post published")));
            return "redirect:/posts/" + id;
        } catch (StalePostException e) {
            response.setStatus(HttpStatus.CONFLICT.value());
            model.addAttribute("stale", true);
        } catch (PublishRejectedException e) {
            response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
            errors = e.errors();
        } catch (DataIntegrityViolationException e) {
            if (!(e.getCause() instanceof ConstraintViolationException violation
                    && "post_site_slug_key".equals(violation.getConstraintName()))) {
                throw e;
            }
            response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
            errors = Map.of("slug", PublishingService.SLUG_TAKEN);
        }
        return show(publishing.preview(id), slug, errors, model);
    }

    @PostMapping("/posts/{id}/unpublish")
    String unpublish(@PathVariable UUID id, RedirectAttributes redirect) {
        publishing.unpublish(id);
        redirect.addFlashAttribute("toasts", List.of(Toast.success("Post is not public")));
        return "redirect:/posts/" + id;
    }

    /**
     * @param typedSlug what the writer sent, kept in the field, or null to show the suggestion
     */
    private static String show(Preview preview, String typedSlug, Map<String, String> errors, Model model) {
        model.addAttribute("preview", preview);
        model.addAttribute("slug", typedSlug == null ? preview.slug() : typedSlug);
        model.addAttribute("errors", errors);
        return "posts/preview";
    }
}
