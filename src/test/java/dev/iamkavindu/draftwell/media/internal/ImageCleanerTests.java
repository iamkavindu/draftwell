package dev.iamkavindu.draftwell.media.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Colours. What is refused, turned and shrunk is in {@link MediaTests}. */
class ImageCleanerTests {

    private final ImageCleaner cleaner = new ImageCleaner();

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    private int cleanedPixel(byte[] file) throws Exception {
        BufferedImage image =
                ImageIO.read(new ByteArrayInputStream(cleaner.clean(file).content()));
        return image.getRGB(image.getWidth() / 2, image.getHeight() / 2);
    }

    /** Every pixel has the same value in each band, as the highest byte of the sample. */
    private static BufferedImage grey(int sampleType, int width, int value, int alpha) {
        int shift = sampleType == DataBuffer.TYPE_USHORT ? 257 : 1;
        ComponentColorModel model = new ComponentColorModel(
                ColorSpace.getInstance(ColorSpace.CS_GRAY), true, false, Transparency.TRANSLUCENT, sampleType);
        WritableRaster raster = model.createCompatibleWritableRaster(width, 40);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < width; x++) {
                raster.setPixel(x, y, new int[] {value * shift, alpha * shift});
            }
        }
        return new BufferedImage(model, raster, false, null);
    }

    private static BufferedImage filled(int type, int argb) {
        BufferedImage image = new BufferedImage(40, 40, type);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) {
                image.setRGB(x, y, argb);
            }
        }
        return image;
    }

    /** Puts a colour profile right after the header of a PNG. */
    private static byte[] withProfile(byte[] png, byte[] profile) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.writeBytes("iCCPname\0\0".getBytes(StandardCharsets.ISO_8859_1));
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(data)) {
            deflater.write(profile);
        }
        CRC32 crc = new CRC32();
        crc.update(data.toByteArray());
        int header = 8 + 25;
        return ByteBuffer.allocate(png.length + data.size() + 8)
                .put(png, 0, header)
                .putInt(data.size() - 4)
                .put(data.toByteArray())
                .putInt((int) crc.getValue())
                .put(png, header, png.length - header)
                .array();
    }

    private static byte[] linearProfile() {
        return ICC_Profile.getInstance(ColorSpace.CS_LINEAR_RGB).getData();
    }

    @ParameterizedTest
    @ValueSource(ints = {DataBuffer.TYPE_BYTE, DataBuffer.TYPE_USHORT})
    void greyWithTransparencyKeepsItsBrightness(int sampleType) throws Exception {
        assertThat(cleanedPixel(encode(grey(sampleType, 40, 0x64, 0x80), "png")))
                .isEqualTo(0x80646464);
        // Also when it is shrunk.
        assertThat(cleanedPixel(encode(grey(sampleType, 2400, 0x64, 0xFF), "png")))
                .isEqualTo(0xFF646464);
    }

    @Test
    void ordinaryColoursAreNotChanged() throws Exception {
        for (int type :
                new int[] {BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_BYTE_INDEXED}) {
            assertThat(cleanedPixel(encode(filled(type, 0xFF336699), "png"))).isEqualTo(0xFF336699);
        }
        BufferedImage grey = new BufferedImage(40, 40, BufferedImage.TYPE_BYTE_GRAY);
        Arrays.fill(((java.awt.image.DataBufferByte) grey.getRaster().getDataBuffer()).getData(), (byte) 0x64);
        assertThat(cleanedPixel(encode(grey, "png"))).isEqualTo(0xFF646464);
        assertThat(cleanedPixel(encode(grey, "jpeg"))).isEqualTo(0xFF646464);
    }

    @Test
    void aPngWithAColourProfileIsConvertedToSrgb() throws Exception {
        // 0x64 as linear light is 0xA8 in sRGB.
        int opaque = cleanedPixel(
                withProfile(encode(filled(BufferedImage.TYPE_INT_RGB, 0xFF646464), "png"), linearProfile()));
        assertThat(opaque & 0xFF).isCloseTo(0xA8, within(1));

        int transparent = cleanedPixel(
                withProfile(encode(filled(BufferedImage.TYPE_INT_ARGB, 0x80640000), "png"), linearProfile()));
        assertThat(transparent >>> 24).isEqualTo(0x80);
        assertThat(transparent >> 16 & 0xFF).isCloseTo(0xA8, within(1));
        assertThat(transparent & 0xFF).isCloseTo(0, within(1));
    }

    @Test
    void aDamagedOrGreyProfileIsIgnored() throws Exception {
        byte[] png = encode(filled(BufferedImage.TYPE_INT_RGB, 0xFF336699), "png");

        assertThat(cleanedPixel(withProfile(png, new byte[200]))).isEqualTo(0xFF336699);
        assertThat(cleanedPixel(withProfile(
                        png, ICC_Profile.getInstance(ColorSpace.CS_GRAY).getData())))
                .isEqualTo(0xFF336699);
    }

    @Test
    void aCmykJpegIsRefusedWithTheReason() throws Exception {
        WritableRaster inks = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, 40, 40, 4, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var output = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(inks, null, null), null);
        } finally {
            writer.dispose();
        }

        assertThatThrownBy(() -> cleaner.clean(out.toByteArray()))
                .isInstanceOf(RefusedImageException.class)
                .hasMessageContaining("CMYK");
    }
}
