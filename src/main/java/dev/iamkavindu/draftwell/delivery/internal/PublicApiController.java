package dev.iamkavindu.draftwell.delivery.internal;

import dev.iamkavindu.draftwell.content.ContentApi;
import dev.iamkavindu.draftwell.identity.IdentityApi;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Published posts for any site, without sign-in. The contract is {@code
 * specs/005-public-api.openapi.yaml}; a test compares it with the annotations here.
 *
 * <p>Answers name their content type, so Spring does not pick one from the Accept header.
 */
@RestController
@RequestMapping("/api/v1/sites/{siteKey}/posts")
@Tag(name = "Posts", description = "Published posts of one site")
@ApiResponse(responseCode = "304", description = "Nothing changed", content = @Content)
@ApiResponse(
        responseCode = "404",
        description = "No such published post or site",
        content =
                @Content(
                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                        schema = @Schema(implementation = ProblemDetail.class)))
class PublicApiController {

    private static final Logger log = LoggerFactory.getLogger(PublicApiController.class);

    private final IdentityApi identity;
    private final ContentApi content;

    PublicApiController(IdentityApi identity, ContentApi content) {
        this.identity = identity;
        this.content = content;
    }

    @GetMapping
    @Operation(operationId = "listPosts", summary = "List published posts")
    @ApiResponse(responseCode = "200", description = "One page of posts", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "400",
            description = "The page number is not valid",
            content =
                    @Content(
                            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                            schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<PagedModel<ContentApi.PostSummary>> list(
            @PathVariable String siteKey,
            @Parameter(schema = @Schema(type = "integer", format = "int32", minimum = "0", maximum = "1000000"))
                    @RequestParam(defaultValue = "0")
                    int page) {
        if (page < 0 || page > ContentApi.PAGE_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ok(new PagedModel<>(content.publishedPosts(siteId(siteKey), page)));
    }

    @GetMapping("/{slug}")
    @Operation(operationId = "getPost", summary = "Load one published post")
    @ApiResponse(responseCode = "200", description = "The post", useReturnTypeSchema = true)
    ResponseEntity<ContentApi.Post> get(@PathVariable String siteKey, @PathVariable String slug) {
        return ok(content.publishedPost(siteId(siteKey), slug).orElseThrow(PublicApiController::notFound));
    }

    private UUID siteId(String siteKey) {
        return identity.siteIdOf(siteKey).orElseThrow(PublicApiController::notFound);
    }

    /** One answer for every case, so it never tells an unknown site from a draft. */
    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** Without a Cache-Control of our own, Spring Security would add no-store. */
    private static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, no-cache")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    // The handlers are here and not in an advice, so the writer's pages keep their HTML error page.

    @Hidden
    @ExceptionHandler
    ResponseEntity<ProblemDetail> refused(ResponseStatusException e) {
        return problem(HttpStatus.valueOf(e.getStatusCode().value()));
    }

    @Hidden
    @ExceptionHandler
    ResponseEntity<ProblemDetail> notANumber(MethodArgumentTypeMismatchException e) {
        return problem(HttpStatus.BAD_REQUEST);
    }

    @Hidden
    @ExceptionHandler
    ResponseEntity<ProblemDetail> unexpected(Exception e) {
        log.error("Public API request failed", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ProblemDetail.forStatus(status));
    }
}
