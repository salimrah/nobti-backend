package ma.nobti.assist.domain;

import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;

/**
 * Draws a photo again before it leaves our server: upright, not larger than needed, and without what the phone hides
 * in it, such as the place where it was taken.
 */
public final class Photo {

    static final int LONGEST_SIDE = 1600;
    private static final long MOST_PIXELS = 60_000_000;
    private static final Set<String> FORMATS = Set.of("jpeg", "png");

    private Photo() {}

    /** A JPEG, or empty when this is no photo that we can read. */
    public static Optional<byte[]> clean(byte[] file) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return Optional.empty();
            }
            ImageReader reader = readers.next();
            try {
                if (!FORMATS.contains(reader.getFormatName().toLowerCase(java.util.Locale.ROOT))) {
                    return Optional.empty();
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // Checked before reading: a small file can hold a picture that fills the memory.
                if ((long) width * height > MOST_PIXELS) {
                    return Optional.empty();
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int skip = Math.max(1, Math.max(width, height) / (2 * LONGEST_SIDE));
                param.setSourceSubsampling(skip, skip, 0, 0);
                BufferedImage upright = draw(reader.read(0, param), orientation(file));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                return ImageIO.write(upright, "jpg", out) ? Optional.of(out.toByteArray()) : Optional.empty();
            } finally {
                reader.dispose();
            }
        } catch (IIOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Point by point, because the fonts and drawing tools of Java are not in our server image. */
    private static BufferedImage draw(BufferedImage photo, int orientation) {
        double scale = Math.min(1, (double) LONGEST_SIDE / Math.max(photo.getWidth(), photo.getHeight()));
        int width = Math.max(1, (int) Math.round(photo.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(photo.getHeight() * scale));
        boolean sideways = orientation >= 5;
        BufferedImage result = new BufferedImage(sideways ? height : width, sideways ? width : height,
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = average(photo, x, y, width, height);
                switch (orientation) {
                    case 2 -> result.setRGB(width - 1 - x, y, color);
                    case 3 -> result.setRGB(width - 1 - x, height - 1 - y, color);
                    case 4 -> result.setRGB(x, height - 1 - y, color);
                    case 5 -> result.setRGB(y, x, color);
                    case 6 -> result.setRGB(height - 1 - y, x, color);
                    case 7 -> result.setRGB(height - 1 - y, width - 1 - x, color);
                    case 8 -> result.setRGB(y, width - 1 - x, color);
                    default -> result.setRGB(x, y, color);
                }
            }
        }
        return result;
    }

    /** The middle of all points that become this one, so small letters stay readable. */
    private static int average(BufferedImage photo, int x, int y, int width, int height) {
        int left = x * photo.getWidth() / width;
        int top = y * photo.getHeight() / height;
        int right = Math.max(left + 1, (x + 1) * photo.getWidth() / width);
        int bottom = Math.max(top + 1, (y + 1) * photo.getHeight() / height);
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int row = top; row < bottom; row++) {
            for (int column = left; column < right; column++) {
                int color = photo.getRGB(column, row);
                // See-through points of a PNG are white paper.
                int alpha = color >>> 24;
                red += ((color >> 16 & 255) * alpha + 255 * (255 - alpha)) / 255;
                green += ((color >> 8 & 255) * alpha + 255 * (255 - alpha)) / 255;
                blue += ((color & 255) * alpha + 255 * (255 - alpha)) / 255;
            }
        }
        int points = (right - left) * (bottom - top);
        return red / points << 16 | green / points << 8 | blue / points;
    }

    /** How the phone was held: 1 is upright. In the "Exif" part of a JPEG. */
    static int orientation(byte[] file) {
        try {
            ByteBuffer jpeg = ByteBuffer.wrap(file);
            if (jpeg.getShort(0) != (short) 0xFFD8) {
                return 1;
            }
            int at = 2;
            while (at + 4 < file.length && (file[at] & 255) == 0xFF && (file[at + 1] & 255) != 0xDA) {
                int length = jpeg.getShort(at + 2) & 0xFFFF;
                if ((file[at + 1] & 255) == 0xE1
                        && new String(file, at + 4, 4, StandardCharsets.ISO_8859_1).equals("Exif")) {
                    return orientationIn(ByteBuffer.wrap(file, at + 10, length - 8).slice());
                }
                at += 2 + length;
            }
            return 1;
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            return 1;
        }
    }

    private static int orientationIn(ByteBuffer exif) {
        exif.order(exif.getShort(0) == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = exif.getInt(4);
        int entries = exif.getShort(directory) & 0xFFFF;
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + 12 * i;
            if (exif.getShort(entry) == 0x0112) {
                int value = exif.getShort(entry + 8);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }
}
