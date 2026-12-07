package de.cayu.cms.core.media.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;

import de.cayu.cms.core.media.entity.MediaUploader;

@ApplicationScoped
public class MediaUploaderRepository implements PanacheRepositoryBase<MediaUploader, UUID> {
}
