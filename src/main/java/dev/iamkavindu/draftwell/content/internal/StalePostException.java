package dev.iamkavindu.draftwell.content.internal;

/** The post was saved elsewhere after the page was loaded. */
class StalePostException extends RuntimeException {

    StalePostException() {
        super("Post was edited elsewhere", null, false, false);
    }
}
