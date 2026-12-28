package dev.iamkavindu.draftwell.media.internal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.coobird.thumbnailator.Thumbnails;
import net.coobird.thumbnailator.util.exif.ExifFilterUtils;
import net.coobird.thumbnailator.util.exif.ExifUtils;
import net.coobird.thumbnailator.util.exif.Orientation;
import org.springframework.stereotype.Component;

/** Turns an uploaded file into a picture that is safe to publish: checked, upright and without metadata. */
@Component
class ImageCleaner {

    static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_WIDTH = 2000;
    private static final long MAX_PIXELS = 25_000_000;

    private static final String UNREADABLE = "The image cannot be read. The file may be damaged.";

    record Cleaned(String contentType, byte[] content) {}

    /**
     * One at a time, because a decoded picture can take 100 MB of memory.
     *
     * @throws RefusedImageException the file is not a usable JPEG or PNG
     */
    synchronized Cleaned clean(byte[] file) {
        if (file.length > MAX_BYTES) {
            throw RefusedImageException.tooLarge();
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            ImageReader reader = readers.hasNext() ? readers.next() : null;
            String format = reader == null ? "" : reader.getFormatName().toLowerCase();
            if (!format.equals("jpeg") && !format.equals("png")) {
                throw new RefusedImageException("Only JPEG and PNG images can be added.");
            }
            try {
                reader.setInput(input);
                return clean(reader, format, file);
            } finally {
                reader.dispose();
            }
        } catch (RefusedImageException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Java's image readers also throw unchecked exceptions for a damaged file.
            throw new RefusedImageException(UNREADABLE);
        }
    }

    private static Cleaned clean(ImageReader reader, String format, byte[] file) throws IOException {
        // From the header. Decoding first would let a small file fill the memory.
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if ((long) width * height > MAX_PIXELS) {
            throw new RefusedImageException("The image has more than 25 megapixels. Make it smaller and try again.");
        }
        boolean jpeg = format.equals("jpeg");
        Orientation orientation = jpeg ? orientation(file) : null;
        BufferedImage picture = decode(reader);

        // The limit is for the upright picture. In these four orientations it lies on its side.
        boolean sideways = orientation == Orientation.LEFT_TOP
                || orientation == Orientation.RIGHT_TOP
                || orientation == Orientation.RIGHT_BOTTOM
                || orientation == Orientation.LEFT_BOTTOM;
        double scale = Math.min(1, (double) MAX_WIDTH / (sideways ? height : width));
        int type = picture.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        picture = Thumbnails.of(picture)
                .forceSize(shrink(width, scale), shrink(height, scale))
                .imageType(type)
                .asBufferedImage();
        if (orientation != null) {
            // Not as a filter of the step above: the forced size would undo the turn.
            picture = ExifFilterUtils.getFilterForOrientation(orientation).apply(picture);
        }
        var output = Thumbnails.of(picture).scale(1).imageType(type).outputFormat(format);
        if (jpeg) {
            output.outputQuality(0.85);
        }
        var content = new ByteArrayOutputStream();
        output.toOutputStream(content);
        return new Cleaned("image/" + format, content.toByteArray());
    }

    /**
     * How the camera was held, or null if the photo does not say. Read from the file, because Java's
     * metadata reader fails on photos that have their EXIF data before the JFIF header.
     */
    private static Orientation orientation(byte[] jpeg) {
        try {
            // Segments: FF, a type, and a two-byte length that counts itself. DA starts the pixels.
            for (int at = 2; (jpeg[at] & 0xFF) == 0xFF && (jpeg[at + 1] & 0xFF) != 0xDA; ) {
                int length = (jpeg[at + 2] & 0xFF) << 8 | jpeg[at + 3] & 0xFF;
                byte[] content = Arrays.copyOfRange(jpeg, at + 4, at + 2 + length);
                if ((jpeg[at + 1] & 0xFF) == 0xE1
                        && new String(content, StandardCharsets.ISO_8859_1).startsWith("Exif\0\0")) {
                    return ExifUtils.getOrientationFromExif(content);
                }
                at += 2 + length;
            }
        } catch (RuntimeException e) {
            // Damaged metadata is no reason to refuse the picture.
        }
        return null;
    }

    /** A JPEG that was cut off is only worth a warning to Java: the rest of the picture is grey. */
    private static BufferedImage decode(ImageReader reader) throws IOException {
        AtomicBoolean cutOff = new AtomicBoolean();
        reader.addIIOReadWarningListener((source, warning) -> {
            if (warning.contains("Truncated File") || warning.contains("premature end")) {
                cutOff.set(true);
            }
        });
        BufferedImage picture = reader.read(0);
        if (cutOff.get()) {
            throw new RefusedImageException(UNREADABLE);
        }
        return picture;
    }

    private static int shrink(int length, double scale) {
        return Math.max(1, (int) Math.round(length * scale));
    }
}
