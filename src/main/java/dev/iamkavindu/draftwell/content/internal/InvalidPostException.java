package dev.iamkavindu.draftwell.content.internal;

/** A field is over its limit. The message names the field and says what to do. */
class InvalidPostException extends RuntimeException {

    InvalidPostException(String message) {
        super(message, null, false, false);
    }
}
