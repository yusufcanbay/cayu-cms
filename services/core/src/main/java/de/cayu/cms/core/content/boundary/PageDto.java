package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

/**
 * Full page with its draft, for the editor. {@code views}: per language view whether it is published and which
 * required texts are still missing ("EN: 2 Texte fehlen").
 */
public record PageDto(
        UUID id,
        PageType type,
        PageStatus status,
        boolean unpublishedChanges,
        Map<String, TranslationDto> translations,
        Map<String, ViewStateDto> views,
        JsonNode content,
        Instant publishedAt,
        LocalDate postDate,
        Instant dateModified,
        Long version
) {

    /** Whether the page has everything it needs in this view (nothing missing) — only then it may go online there. */
    public boolean complete(final String language) {
        final ViewStateDto view = this.views == null ? null : this.views.get(language);
        return view != null && view.missing().isEmpty();
    }
}
