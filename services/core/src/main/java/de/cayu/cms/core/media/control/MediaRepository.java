package de.cayu.cms.core.media.control;

import tools.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.media.entity.Media;

@ApplicationScoped
public class MediaRepository implements RowDelete<Media> {

    /** Alt texts per medium id ({@code {"de": "…"}}) — for the check that every image is described. */
    public Uni<Map<String, JsonNode>> altTexts() {
        // any order: a map by id
        return this.listAll().map(media -> {
            final Map<String, JsonNode> result = new HashMap<>();
            media.forEach(medium -> result.put(medium.getId().toString(), medium.getAltTexts()));
            return result;
        });
    }

    public Uni<List<Media>> listNewestFirst() {
        return this.find("order by id desc").list();
    }
}
