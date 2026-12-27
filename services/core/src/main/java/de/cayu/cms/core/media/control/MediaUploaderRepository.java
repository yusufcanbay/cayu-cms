package de.cayu.cms.core.media.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.media.entity.MediaUploader;

@ApplicationScoped
public class MediaUploaderRepository implements PanacheRepositoryBase<MediaUploader, UUID> {

    /** The files this person uploaded. */
    public Uni<List<UUID>> listMediaOf(final UUID userId) {
        // any order: only asked whether a file is among them
        final Uni<List<MediaUploader>> uploads = this.list("userId", userId);
        return uploads.map(found -> found.stream().map(MediaUploader::getMediaId).toList());
    }
}
