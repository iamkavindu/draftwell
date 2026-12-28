package dev.iamkavindu.draftwell.media.internal;

import java.awt.color.CMMException;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ColorConvertOp;
import java.awt.image.ComponentColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.coobird.thumbnailator.Thumbnails;
import net.coobird.thumbnailator.util.exif.ExifFilterUtils;
import net.coobird.thumbnailator.util.exif.ExifUtils;
import net.coobird.thumbnailator.util.exif.Orientation;
import org.springframework.stereotype.Component;
import org.w3c.dom.Node;

/** Turns an uploaded file into a picture that is safe to publish: checked, upright and without metadata. */
@Component
class ImageCleaner {

    static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_WIDTH = 2000;
    private static final long MAX_PIXELS = 25_000_000;

    /** Real profiles have a few kilobytes, at most a few megabytes. */
    private static final int MAX_PROFILE_BYTES = 4 * 1024 * 1024;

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
        if (picture.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_CMYK) {
            // Without the printer's profile the colours can only be guessed.
            throw new RefusedImageException(
                    "The image has colours for print (CMYK). Save it with RGB colours and try again.");
        }
        ICC_Profile profile = jpeg ? null : profile(reader);
        if (picture.getColorModel() instanceof ComponentColorModel
                && picture.getRaster().getNumBands() == 2) {
            picture = greyWithAlpha(picture.getRaster());
        }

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
        if (profile != null) {
            toSrgb(picture, profile);
        }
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

    /**
     * Copies the values as they are. Java takes this kind of grey for linear light, and drawing it
     * would make it much brighter.
     */
    private static BufferedImage greyWithAlpha(Raster grey) {
        int width = grey.getWidth();
        int shift = grey.getSampleModel().getSampleSize(0) - 8; // 8 or 16 bits
        BufferedImage picture = new BufferedImage(width, grey.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int[] samples = new int[width * 2];
        int[] row = new int[width];
        for (int y = 0; y < grey.getHeight(); y++) {
            grey.getPixels(0, y, width, 1, samples);
            for (int x = 0; x < width; x++) {
                row[x] = (samples[2 * x + 1] >> shift) << 24 | (samples[2 * x] >> shift) * 0x010101;
            }
            picture.setRGB(0, y, width, 1, row, 0, width);
        }
        return picture;
    }

    /**
     * The colour profile of a PNG, or null if it has none for RGB. Java's PNG reader ignores it, unlike
     * the one for JPEG.
     */
    private static ICC_Profile profile(ImageReader reader) {
        try {
            Node root = reader.getImageMetadata(0).getAsTree("javax_imageio_png_1.0");
            for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (node.getNodeName().equals("iCCP")) {
                    byte[] compressed = (byte[]) ((IIOMetadataNode) node).getUserObject();
                    try (var data = new InflaterInputStream(new ByteArrayInputStream(compressed))) {
                        ICC_Profile profile = ICC_Profile.getInstance(data.readNBytes(MAX_PROFILE_BYTES));
                        return profile.getColorSpaceType() == ColorSpace.TYPE_RGB ? profile : null;
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // Browsers ignore a damaged profile too.
        }
        return null;
    }

    /** Converts the colours in place. Transparency stays as it is. */
    private static void toSrgb(BufferedImage picture, ICC_Profile profile) {
        WritableRaster colours = picture.getRaster()
                .createWritableChild(0, 0, picture.getWidth(), picture.getHeight(), 0, 0, new int[] {0, 1, 2});
        try {
            ICC_Profile[] steps = {profile, ICC_Profile.getInstance(ColorSpace.CS_sRGB)};
            colours.setRect(new ColorConvertOp(steps, null).filter(colours, null));
        } catch (CMMException | IllegalArgumentException e) {
            // The profile cannot be used, so the colours stay as they are.
        }
    }

    private static int shrink(int length, double scale) {
        return Math.max(1, (int) Math.round(length * scale));
    }
}
