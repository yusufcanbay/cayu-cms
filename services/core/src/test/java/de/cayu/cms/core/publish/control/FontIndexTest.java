package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * fonts/index.json of the design system is what every website gets of its fonts (SiteRenderer): it names exactly the files in the folder, and
 * every font tokens.css loads is among them — a font added to the folder or to tokens.css without the index fails here, not on a website.
 */
class FontIndexTest {

    private static final Path FONTS = Path.of("../design-system/fonts");
    private static final Path TOKENS = Path.of("../design-system/css/tokens.css");
    /** A font tokens.css loads: {@code url('../fonts/inter-latin-wght-normal.woff2')} → the file name. */
    private static final Pattern FONT_URL = Pattern.compile("url\\('\\.\\./fonts/([^']+)'\\)");

    @Test
    void theIndexNamesEveryFileInTheFolder() throws IOException {
        final List<String> files;
        try (Stream<Path> found = Files.list(FONTS)) {
            files = found.map(file -> file.getFileName().toString()).filter(name -> !name.equals("index.json")).sorted().toList();
        }
        assertThat(this.index()).containsExactlyElementsOf(files);
    }

    @Test
    void everyFontOfTheTokensIsInTheIndex() throws IOException {
        // the name of the file inside url('../fonts/…')
        final int fileName = 1;
        final Matcher url = FONT_URL.matcher(Files.readString(TOKENS));
        final List<String> loaded = new ArrayList<>();
        while (url.find()) {
            loaded.add(url.group(fileName));
        }
        assertThat(loaded).isNotEmpty();
        assertThat(this.index()).containsAll(loaded);
    }

    private List<String> index() throws IOException {
        return new ObjectMapper().readValue(FONTS.resolve("index.json").toFile(), new TypeReference<>() {
        });
    }
}
