package dev.iamkavindu.draftwell.media.internal;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;

/** Uploads from the editor. The script shows the {@code detail} of an error to the writer. */
@RestController
class MediaController {

    private static final Logger log = LoggerFactory.getLogger(MediaController.class);

    private final MediaService media;

    MediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping("/media")
    ResponseEntity<Map<String, UUID>> upload(@RequestParam MultipartFile file) throws IOException {
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", media.add(file.getBytes())));
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> refused(RefusedImageException e) {
        return problem(
                e.isTooLarge() ? HttpStatus.CONTENT_TOO_LARGE : HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    /** Over Spring's own limit, so the file was never read. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> farTooLarge(MaxUploadSizeExceededException e) {
        return refused(RefusedImageException.tooLarge());
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> storageFailed(SdkException e) {
        log.error("Image could not be stored", e);
        return problem(HttpStatus.BAD_GATEWAY, "The image could not be stored. Try again in a moment.");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
