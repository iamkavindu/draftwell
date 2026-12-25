package dev.iamkavindu.draftwell.content.internal;

import java.util.Map;

/** The post cannot be published as it is. Messages are keyed by field: title, body or slug. */
class PublishRejectedException extends RuntimeException {

    private final transient Map<String, String> errors;

    PublishRejectedException(Map<String, String> errors) {
        super("Post cannot be published", null, false, false);
        this.errors = Map.copyOf(errors);
    }

    Map<String, String> errors() {
        return errors;
    }
}
