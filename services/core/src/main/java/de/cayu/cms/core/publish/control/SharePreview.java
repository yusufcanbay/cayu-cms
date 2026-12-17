package de.cayu.cms.core.publish.control;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.publish.control.SiteModel.MediaFile;

/**
 * The preview when a page is shared in a messenger or a social network (Open Graph, https://ogp.me): its image and its language — title,
 * description and address are the ones the page has anyway (ticket #9). Made from what is there, no field of its own.
 */
@ApplicationScoped
public class SharePreview {

    @Inject
    SiteMedia media;

    @Inject
    SiteLayout layout;

    /**
     * The image a shared link shows: the first picture of the page (in the order the page shows them), else the logo, else none.
     * Messengers load it from outside, so its address is whole ({@code base} = the address of the website). A drawing (SVG) is
     * left out — messengers show none.
     *
     * @param pageMedia the media of this page as its blocks used them ({@code <id>} or {@code <id>-crop-…} for a section)
     * @return {@code src} and {@code alt} (empty if the image says nothing on its own), or null
     */
    Map<String, String> image(final SiteModel model, final Set<String> pageMedia, final String view, final String base) {
        for (final String used : pageMedia) {
            final MediaFile file = model.media().get(used);
            if (isPicture(file)) {
                return this.imageData(file, this.media.srcWidth(file), view, base);
            }
        }
        final MediaFile logo = this.layout.logo(model);
        if (isPicture(logo)) {
            return this.imageData(logo, this.media.srcWidth(logo), view, base);
        }
        return null;
    }

    /** The language of the page in the form Open Graph wants: {@code de_DE}, {@code en_DE} (language of the page, country of the website). */
    static String locale(final SiteModel model, final String htmlLang) {
        final Locale locale = model.country().locale(htmlLang);
        return locale.getLanguage() + "_" + locale.getCountry();
    }

    private Map<String, String> imageData(final MediaFile file, final Integer width, final String view, final String base) {
        final Map<String, String> data = new LinkedHashMap<>();
        final String path = this.media.mediaUrl(SiteRenderer.PUBLIC, file, width);
        data.put(TemplateData.SRC, base + path);
        data.put(TemplateData.ALT, SiteViews.textIn(file.altTexts(), view));
        return data;
    }

    /** A whole picture: not a section, video or subtitles, and not a drawing — {@link MediaFile#isImage()} leaves SVG out itself. */
    private static boolean isPicture(final MediaFile file) {
        return file != null && file.isImage();
    }
}
