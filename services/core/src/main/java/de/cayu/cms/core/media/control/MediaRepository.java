package de.cayu.cms.core.media.control;

import de.cayu.cms.core.media.entity.Media;
import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@ApplicationScoped
public class MediaRepository implements PanacheRepositoryBase<Media, UUID> {

    /** Alt texts per medium id ({@code {"de": "…"}}) — for the check that every image is described. */
    public Uni<Map<String, JsonNode>> altTexts() {
        return this.listAll().map(media -> {
            final Map<String, JsonNode> result = new HashMap<>();
            media.forEach(medium -> result.put(medium.getId().toString(), medium.getAltTexts()));
            return result;
        });
    }
}
