package ma.nobti.media;

import ma.nobti.media.application.storage.FileTypeDetector;
import ma.nobti.media.application.storage.FileTypeDetector.FileType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class FileTypeDetectorTest {

    @ParameterizedTest
    @CsvSource({
            "JPEG, ffd8ffe000104a464946",
            "PNG,  89504e470d0a1a0a0000000d49484452",
            "GIF,  4749463839610100",
            "WEBP, 524946461a000000574542505650384c",
            "HEIC, 00000018667479706865696300000000",
            "PDF,  255044462d312e34"})
    void recognizesAcceptedTypes(FileType type, String hex) {
        assertThat(FileTypeDetector.detect(HexFormat.of().parseHex(hex))).contains(type);
    }

    @Test
    void refusesEverythingElse() {
        for (String content : new String[]{"", "<script>", "RIFF1234WAVE", "MZ", "1234ftypmp42"}) {
            assertThat(FileTypeDetector.detect(content.getBytes(StandardCharsets.ISO_8859_1))).as(content).isEmpty();
        }
    }
}
