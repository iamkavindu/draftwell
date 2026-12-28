package dev.iamkavindu.draftwell.content.internal;

import io.github.wimdeblauwe.shadleaf.toast.Toast;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class PostController {

    private static final String STATUS_FRAGMENT = "posts/editor :: save-status";

    private final PostService posts;

    PostController(PostService posts) {
        this.posts = posts;
    }

    @GetMapping("/posts")
    String list(@RequestParam(defaultValue = "0") int page, Model model) {
        Page<PostSummary> summaries = posts.list(page);
        if (page > 0 && summaries.isEmpty()) {
            // Past the end, for example an old link after posts were deleted.
            return "redirect:/posts?page=" + Math.max(summaries.getTotalPages() - 1, 0);
        }
        model.addAttribute("posts", summaries);
        return "posts/list";
    }

    @PostMapping("/posts")
    String create() {
        return "redirect:/posts/" + posts.create().getId();
    }

    @GetMapping("/posts/{id}")
    String edit(@PathVariable UUID id, Model model) {
        Post post = posts.get(id);
        model.addAttribute("postId", post.getId());
        model.addAttribute("postName", dialogName(post.getTitle()));
        model.addAttribute("form", PostForm.of(post));
        model.addAttribute("version", post.getVersion());
        model.addAttribute("statusLabel", posts.statusLabel(post));
        model.addAttribute("published", PostStatus.PUBLISHED.equals(post.getStatus()));
        return "posts/editor";
    }

    /**
     * Save button and autosave. The answer is always the status fragment: the message and the hidden
     * version input. 200 saved, 409 edited elsewhere, 422 over a limit. A save from the Preview
     * button ({@code then=preview}) that succeeded also tells htmx to open the preview.
     */
    @PostMapping("/posts/{id}")
    String save(
            @PathVariable UUID id,
            PostForm form,
            @RequestParam(required = false) String then,
            Model model,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (form.version() == null) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return null;
        }
        model.addAttribute("postId", id);
        model.addAttribute("version", form.version());
        try {
            Post saved = posts.save(id, form);
            model.addAttribute("kind", "saved");
            model.addAttribute("version", saved.getVersion());
            Instant now = Instant.now();
            model.addAttribute("savedAtIso", now.toString());
            model.addAttribute("savedAtText", TimeText.time(now));
            model.addAttribute("statusLabel", posts.statusLabel(saved));
            if ("preview".equals(then)) {
                response.setHeader("HX-Redirect", request.getContextPath() + "/posts/" + id + "/preview");
            }
        } catch (StalePostException e) {
            response.setStatus(HttpStatus.CONFLICT.value());
            model.addAttribute("kind", "conflict");
        } catch (InvalidPostException e) {
            response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
            model.addAttribute("kind", "invalid");
            model.addAttribute("message", e.getMessage());
        }
        return STATUS_FRAGMENT;
    }

    @PostMapping("/posts/{id}/delete")
    String delete(@PathVariable UUID id, RedirectAttributes redirect) {
        posts.delete(id);
        redirect.addFlashAttribute("toasts", List.of(Toast.success("Post deleted")));
        return "redirect:/posts";
    }

    /**
     * The name shown in the delete question. A very long title is cut, so the question stays
     * readable.
     */
    private static String dialogName(String title) {
        String name = title.isBlank() ? "Untitled" : title.strip();
        // Counted in code points, so an emoji is never cut in half.
        return name.codePointCount(0, name.length()) <= 80
                ? name
                : name.substring(0, name.offsetByCodePoints(0, 80)) + "…";
    }
}
