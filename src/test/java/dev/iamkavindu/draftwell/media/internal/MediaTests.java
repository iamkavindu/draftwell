package dev.iamkavindu.draftwell.media.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.iamkavindu.draftwell.TestcontainersConfiguration;
import dev.iamkavindu.draftwell.content.internal.Writer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import software.amazon.awssdk.core.exception.SdkClientException;

/** Uploads through the real security chain into SeaweedFS, and images in previews and published posts. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MediaTests {

    /** EXIF data that says: turn a quarter clockwise. */
    private static final byte[] TURNED = {
        (byte) 0xFF,
        (byte) 0xE1,
        0,
        34,
        'E',
        'x',
        'i',
        'f',
        0,
        0,
        'M',
        'M',
        0,
        42,
        0,
        0,
        0,
        8,
        0,
        1,
        1,
        0x12,
        0,
        3,
        0,
        0,
        0,
        1,
        0,
        6,
        0,
        0,
        0,
        0,
        0,
        0
    };

    @Autowired
    MockMvc mvc;

    @MockitoSpyBean
    ImageStorage storage;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClientRegistrationRepository registrations;

    Writer ada;
    Writer grace;

    @BeforeEach
    void setUp() {
        Writer.deleteAll(jdbc);
        ada = Writer.create(jdbc, registrations, "1001");
        grace = Writer.create(jdbc, registrations, "1002");
    }

    // --- helpers -------------------------------------------------------------------------------

    /** Left half red, right half blue. */
    private static byte[] picture(int width, int height, String format) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height);
        graphics.dispose();
        return encode(image, format);
    }

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    private static byte[] turned(byte[] jpeg) {
        byte[] result = new byte[jpeg.length + TURNED.length];
        System.arraycopy(jpeg, 0, result, 0, 2);
        System.arraycopy(TURNED, 0, result, 2, TURNED.length);
        System.arraycopy(jpeg, 2, result, 2 + TURNED.length, jpeg.length - 2);
        return result;
    }

    private MockHttpServletResponse send(RequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse upload(Writer who, byte[] file) throws Exception {
        return mvc.perform(multipart("/media")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", file))
                        .with(who.signedIn())
                        .with(csrf().asHeader()))
                .andReturn()
                .getResponse();
    }

    private UUID added(Writer who, byte[] file) throws Exception {
        MockHttpServletResponse response = upload(who, file);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        Matcher id = Pattern.compile("\\{\"id\":\"([0-9a-f-]{36})\"}").matcher(response.getContentAsString());
        assertThat(id.matches()).isTrue();
        return UUID.fromString(id.group(1));
    }

    private HttpResponse<byte[]> load(String key) throws Exception {
        try (HttpClient reader = HttpClient.newHttpClient()) {
            return reader.send(
                    HttpRequest.newBuilder(URI.create(storage.address(key))).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    private BufferedImage stored(String key) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(load(key).body()));
    }

    private int rows() {
        return jdbc.queryForObject("select count(*) from media", Integer.class);
    }

    private UUID draft(Writer who, String markdown) throws Exception {
        String location = send(post("/posts").with(who.signedIn()).with(csrf())).getRedirectedUrl();
        UUID id = UUID.fromString(location.substring("/posts/".length()));
        assertThat(send(post("/posts/" + id)
                                .with(who.signedIn())
                                .with(csrf())
                                .param("title", "Title")
                                .param("markdown", markdown)
                                .param("version", version(id)))
                        .getStatus())
                .isEqualTo(200);
        return id;
    }

    private String version(UUID id) {
        return jdbc.queryForObject("select version from post where id = ?", String.class, id);
    }

    private String preview(Writer who, UUID id) throws Exception {
        return send(get("/posts/" + id + "/preview").with(who.signedIn())).getContentAsString();
    }

    private MockHttpServletResponse publish(Writer who, UUID id) throws Exception {
        return send(post("/posts/" + id + "/publish")
                .with(who.signedIn())
                .with(csrf())
                .param("version", version(id))
                .param("slug", "post"));
    }

    // --- uploading -----------------------------------------------------------------------------

    @Test
    void jpegAndPngCanBeLoadedByAnyone() throws Exception {
        for (String format : List.of("jpeg", "png")) {
            UUID id = added(ada, picture(40, 30, format));

            HttpResponse<byte[]> response = load(id + (format.equals("png") ? ".png" : ".jpg"));

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type")).contains("image/" + format);
            assertThat(response.headers().firstValue("Cache-Control")).contains("public, max-age=31536000, immutable");
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(response.body()));
            assertThat(List.of(image.getWidth(), image.getHeight())).isEqualTo(List.of(40, 30));
        }
    }

    @Test
    void aTurnedPhotoComesOutUprightAndWithoutMetadata() throws Exception {
        UUID id = added(ada, turned(picture(400, 200, "jpeg")));

        BufferedImage image = stored(id + ".jpg");

        assertThat(List.of(image.getWidth(), image.getHeight())).isEqualTo(List.of(200, 400));
        assertThat(new Color(image.getRGB(100, 20)).getRed()).isGreaterThan(200);
        assertThat(new Color(image.getRGB(100, 380)).getBlue()).isGreaterThan(200);
        assertThat(new String(load(id + ".jpg").body(), StandardCharsets.ISO_8859_1))
                .doesNotContain("Exif");
    }

    @Test
    void theWidthLimitIsForTheUprightPicture() throws Exception {
        assertThat(stored(added(ada, picture(3000, 1500, "png")) + ".png"))
                .returns(2000, BufferedImage::getWidth)
                .returns(1000, BufferedImage::getHeight);
        assertThat(stored(added(ada, turned(picture(3000, 1500, "jpeg"))) + ".jpg"))
                .returns(1500, BufferedImage::getWidth)
                .returns(3000, BufferedImage::getHeight);
    }

    @Test
    void transparencyIsKept() throws Exception {
        byte[] png = encode(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB), "png");

        assertThat(stored(added(ada, png) + ".png").getRGB(5, 5) >>> 24).isZero();
    }

    @Test
    void filesThatAreNotUsableAreRefusedAndNothingIsStored() throws Exception {
        clearInvocations(storage);
        byte[] jpeg = picture(300, 300, "jpeg");
        byte[] png = picture(300, 300, "png");
        // One bit per pixel, all the same: 30 megapixels in a few kilobytes.
        byte[] huge = encode(new BufferedImage(6000, 5000, BufferedImage.TYPE_BYTE_BINARY), "png");
        assertThat(huge.length).isLessThan(100_000);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("svg", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8));
        files.put("text", "Not a picture".getBytes(StandardCharsets.UTF_8));
        files.put("empty", new byte[0]);
        files.put("gif", picture(10, 10, "gif"));
        files.put("cut-off jpeg", Arrays.copyOf(jpeg, jpeg.length / 2));
        files.put("cut-off png", Arrays.copyOf(png, png.length / 2));
        files.put("too many pixels", huge);

        for (var file : files.entrySet()) {
            MockHttpServletResponse response = upload(ada, file.getValue());

            assertThat(response.getStatus()).as(file.getKey()).isEqualTo(422);
            assertThat(response.getContentType()).isEqualTo("application/problem+json");
            assertThat(response.getContentAsString()).contains("\"detail\":\"");
        }
        assertThat(upload(ada, new byte[ImageCleaner.MAX_BYTES + 1]).getStatus())
                .isEqualTo(413);
        assertThat(rows()).isZero();
        verify(storage, never()).put(any(), any(), any());
    }

    @Test
    void uploadingNeedsASignedInWriterAndACsrfToken() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", picture(10, 10, "png"));

        assertThat(send(multipart("/media").file(file).with(csrf())).getStatus())
                .isEqualTo(302);
        assertThat(send(multipart("/media").file(file).with(ada.signedIn())).getStatus())
                .isEqualTo(403);
        assertThat(rows()).isZero();
    }

    @Test
    void whenTheStorageFailsTheWriterIsToldAndNoRowIsLeft() throws Exception {
        doThrow(SdkClientException.create("secret detail")).when(storage).put(any(), any(), any());

        MockHttpServletResponse response = upload(ada, picture(10, 10, "png"));

        assertThat(response.getStatus()).isEqualTo(502);
        assertThat(response.getContentAsString())
                .contains("could not be stored")
                .doesNotContain("secret detail");
        assertThat(rows()).isZero();
    }

    // --- posts ---------------------------------------------------------------------------------

    @Test
    void previewPublishedPostAndPublicApiHaveTheFullAddress() throws Exception {
        UUID image = added(ada, picture(10, 10, "png"));
        UUID id = draft(ada, "![A cat](media:" + image + ")");
        String address = storage.address(image + ".png");

        assertThat(preview(ada, id)).contains("src=\"" + address + "\"").doesNotContain("An image is missing");
        assertThat(publish(ada, id).getStatus()).isEqualTo(302);
        assertThat(jdbc.queryForObject("select html from published_post where post_id = ?", String.class, id))
                .contains(address);
        assertThat(send(get("/api/v1/sites/key-1001/posts/post")).getContentAsString())
                .contains(address);
    }

    @Test
    void anUnknownImageAndAnotherSitesImageAreBothMissing() throws Exception {
        UUID graces = added(grace, picture(10, 10, "png"));

        for (UUID image : List.of(graces, UUID.randomUUID())) {
            UUID id = draft(ada, "![A cat](media:" + image + ")");

            assertThat(preview(ada, id)).contains("An image is missing").doesNotContain(image + ".png");
            MockHttpServletResponse refused = publish(ada, id);
            assertThat(refused.getStatus()).isEqualTo(422);
            assertThat(refused.getContentAsString()).contains("An image in the body cannot be found");
        }
        assertThat(jdbc.queryForObject("select count(*) from published_post", Integer.class))
                .isZero();
    }

    // --- settings ------------------------------------------------------------------------------

    @Test
    void everySettingIsRequired() {
        URI endpoint = URI.create("http://localhost:1");
        assertThat(new MediaSettings(endpoint, "b", "k", "s", "https://img.example/").publicUrl())
                .isEqualTo("https://img.example");
        assertThatThrownBy(() -> new MediaSettings(null, "b", "k", "s", "https://img.example"))
                .hasMessageContaining("DRAFTWELL_MEDIA_ENDPOINT");
        assertThatThrownBy(() -> new MediaSettings(endpoint, "b", "k", "s", ""))
                .hasMessageContaining("DRAFTWELL_MEDIA_PUBLIC_URL");
        assertThatThrownBy(() -> new MediaSettings(endpoint, "b", "k", "s", "img.example"))
                .hasMessageContaining("https://");
    }
}
