package de.cayu.cms.core.media.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Who uploaded a file (table media_uploader, V7) — only for uploads by a person, from V7 on. */
@Entity
@Table(name = "media_uploader")
public class MediaUploader {

    @Id
    @Column(name = "media_id")
    private UUID mediaId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    public static MediaUploader of(final UUID mediaId, final UUID userId) {
        final MediaUploader uploader = new MediaUploader();
        uploader.mediaId = mediaId;
        uploader.userId = userId;
        return uploader;
    }

    public UUID getMediaId() { return this.mediaId; }
    public UUID getUserId() { return this.userId; }
}
