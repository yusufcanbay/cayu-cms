package de.cayu.cms.core.sitetemplate.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Files of a template: photos everywhere, videos and subtitles in the built-in ones. */
class TemplatePhotosTest {

    @Test
    void videosAndSubtitlesBesidesPhotos() {
        assertThat(TemplatePhotos.isMediaFileName("rundgang.webm")).isTrue();
        assertThat(TemplatePhotos.isMediaFileName("rundgang-de.vtt")).isTrue();
        assertThat(TemplatePhotos.isMediaFileName("hero.jpg")).isTrue();
        // one dot only, no other kinds
        assertThat(TemplatePhotos.isMediaFileName("rundgang.de.vtt")).isFalse();
        assertThat(TemplatePhotos.isMediaFileName("film.avi")).isFalse();
        // own templates and their ZIP files stay with photos
        assertThat(TemplatePhotos.isFileName("rundgang.webm")).isFalse();
    }

    @Test
    void theTypeOfEachKind() {
        assertThat(TemplatePhotos.typeOf("a.webm")).isEqualTo("video/webm");
        assertThat(TemplatePhotos.typeOf("a.mp4")).isEqualTo("video/mp4");
        assertThat(TemplatePhotos.typeOf("a.vtt")).isEqualTo("text/vtt");
        assertThat(TemplatePhotos.typeOf("a.webp")).isEqualTo("image/webp");
        assertThat(TemplatePhotos.typeOf("a.jpg")).isEqualTo("image/jpeg");
    }
}
