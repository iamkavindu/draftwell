package dev.iamkavindu.draftwell.media.internal;

/** The file cannot be used. The message is for the writer. */
class RefusedImageException extends RuntimeException {

    private final boolean tooLarge;

    private RefusedImageException(String message, boolean tooLarge) {
        super(message, null, false, false);
        this.tooLarge = tooLarge;
    }

    RefusedImageException(String message) {
        this(message, false);
    }

    static RefusedImageException tooLarge() {
        return new RefusedImageException("The image is larger than 5 MB. Make it smaller and try again.", true);
    }

    /** True if the file has too many bytes, whatever is in it. */
    boolean isTooLarge() {
        return tooLarge;
    }
}
