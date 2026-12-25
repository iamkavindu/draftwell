package dev.iamkavindu.draftwell.content.internal;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The post does not exist, or belongs to another site. The two cases are not told apart. */
@ResponseStatus(HttpStatus.NOT_FOUND)
class PostNotFoundException extends RuntimeException {

    PostNotFoundException() {
        super("Post not found", null, false, false);
    }
}
