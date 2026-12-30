package ma.nobti.assist;

import ma.nobti.assist.domain.Photo;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class PhotoTest {

    /** Red on the left, blue on the right. */
    static byte[] picture(int width, int height, String format) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                image.setRGB(x, y, x < width / 2 ? 0xFF0000 : 0x0000FF);
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] jpeg(int width, int height) {
        return picture(width, height, "jpg");
    }

    private static BufferedImage clean(byte[] file) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(Photo.clean(file).orElseThrow()));
    }

    /** As a phone that was held sideways writes it: the picture lies, and a number says how to turn it. */
    private static byte[] turned(byte[] jpeg, int orientation) {
        byte[] exif = HexFormat.of().parseHex("FFE10022" + "457869660000" + "4D4D002A00000008" + "0001"
                + "0112000300000001000" + orientation + "0000" + "00000000");
        byte[] file = new byte[jpeg.length + exif.length];
        file[0] = jpeg[0];
        file[1] = jpeg[1];
        System.arraycopy(exif, 0, file, 2, exif.length);
        System.arraycopy(jpeg, 2, file, 2 + exif.length, jpeg.length - 2);
        return file;
    }

    @Test
    void largePhotosBecomeSmaller() throws IOException {
        BufferedImage small = clean(jpeg(4000, 1000));
        assertThat(small.getWidth()).isEqualTo(1600);
        assertThat(small.getHeight()).isEqualTo(400);
        assertThat(clean(jpeg(200, 100)).getWidth()).isEqualTo(200);
        assertThat(clean(picture(200, 100, "png")).getWidth()).isEqualTo(200);
    }

    @Test
    void aSidewaysPhotoIsUprightAndHidesNothing() throws IOException {
        byte[] file = turned(jpeg(200, 100), 6);

        BufferedImage upright = clean(file);

        assertThat(upright.getWidth()).isEqualTo(100);
        assertThat(upright.getHeight()).isEqualTo(200);
        // Turned to the right, the left side is on top.
        assertThat(upright.getRGB(50, 10) >> 16 & 255).isGreaterThan(200);
        assertThat(upright.getRGB(50, 190) & 255).isGreaterThan(200);
        assertThat(new String(file, StandardCharsets.ISO_8859_1)).contains("Exif");
        assertThat(new String(Photo.clean(file).orElseThrow(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void otherFilesAreRefused() {
        assertThat(Photo.clean(new byte[0])).isEmpty();
        assertThat(Photo.clean("%PDF-1.7".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(Photo.clean(picture(20, 10, "gif"))).isEmpty();
        byte[] cut = java.util.Arrays.copyOf(jpeg(200, 100), 60);
        assertThat(Photo.clean(cut)).isEmpty();
    }

    @Test
    void aPictureThatWouldFillTheMemoryIsRefused() {
        // The header of a PNG with 50,000 x 50,000 points.
        byte[] bomb = HexFormat.of().parseHex("89504E470D0A1A0A0000000D49484452" + "0000C3500000C350" + "0802000000"
                + "00000000");
        assertThat(Photo.clean(bomb)).isEmpty();
    }
}
