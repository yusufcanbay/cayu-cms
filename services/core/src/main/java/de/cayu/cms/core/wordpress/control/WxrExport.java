package de.cayu.cms.core.wordpress.control;

import java.time.LocalDate;
import java.util.List;

/**
 * What a WordPress export (WXR) holds that CaYu takes over: the address of the old site (base_blog_url, else base_site_url) and its items.
 */
public record WxrExport(String siteUrl, String title, List<Item> items) {

    /**
     * A page, post or attachment. {@code attachmentUrl} and {@code altText} only for attachments,
     * {@code thumbnailId} = id of the featured image (posts), {@code link} = its address on the old site, {@code menuEntry} only for menu entries.
     */
    public record Item(long id, String type, String status, String title, String slug, String content, LocalDate date,
                       String attachmentUrl, String altText, Long thumbnailId, String link, MenuEntry menuEntry) {

        public boolean isMenuEntry() {
            return this.menuEntry != null;
        }

        public boolean isPage() {
            return "page".equals(this.type);
        }

        public boolean isPost() {
            return "post".equals(this.type);
        }

        public boolean isAttachment() {
            return "attachment".equals(this.type);
        }
    }

    /**
     * An entry of a WordPress menu: its menu (by name), position, the entry above it (0: none), what it points to — {@code type} "post_type" with
     * {@code object} "page"/"post" and its id, "custom" with its {@code url}, "taxonomy" (a category, which CaYu does not have).
     */
    public record MenuEntry(String menu, int order, long parent, String type, String object, long objectId, String url) {
    }
}
