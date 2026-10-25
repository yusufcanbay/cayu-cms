package de.cayu.cms.core.wordpress.control;

import java.time.LocalDate;
import java.util.List;

/**
 * What a WordPress export (WXR) holds that CaYu takes over: the address of the old site and its items.
 */
public record WxrExport(String baseSiteUrl, List<Item> items) {

    /**
     * A page, post or attachment. {@code attachmentUrl} and {@code altText} only for attachments,
     * {@code thumbnailId} = id of the featured image (posts).
     */
    public record Item(long id, String type, String status, String title, String slug, String content, LocalDate date,
                       String attachmentUrl, String altText, Long thumbnailId) {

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
}
