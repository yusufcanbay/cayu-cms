package de.cayu.cms.core.version.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The website online while a new version is worked on (site setting {@value #KEY}): it was kept as an export ({@link #file}), its forms stayed in the
 * database — hidden in the admin, still taking the answers of the website outside — and its settings of the website (name, languages) go with those
 * answers. While it is set, nothing is written to the website outside (SiteGenerator): the people see the old one until the new one goes online.
 */
@ApplicationScoped
public class ParkedSite {

    public static final String KEY = "parkedSite";
    private static final String FORMS = "forms";
    private static final String SITE = "site";
    private static final String SINCE = "since";
    private static final String DIRECTORY = "site-versions";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    ObjectMapper objectMapper;

    /** The forms of the website online, its setting {@code site} as it was, since when a new version is worked on. */
    public record Parked(Set<UUID> forms, JsonNode site, Instant since) {
    }

    /** The website online, if a new version is worked on — in the caller's session, or in its own. */
    @WithSession
    public Uni<Optional<Parked>> find() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(found -> Optional.ofNullable(found).map(value -> this.toParked(value.getValue())));
    }

    /** Remembers the website online — in the caller's transaction. */
    Uni<Void> remember(final Set<UUID> forms, final JsonNode site) {
        final ObjectNode value = this.objectMapper.createObjectNode();
        final ArrayNode ids = value.putArray(FORMS);
        forms.forEach(id -> ids.add(id.toString()));
        value.set(SITE, site);
        value.put(SINCE, Instant.now().toString());
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }

    /** No new version any more — in the caller's transaction. */
    Uni<Void> forget() {
        return this.siteSettingRepository.deleteById(KEY).replaceWithVoid();
    }

    /** Where the website online is kept as an export (beside the media: their volume is the one backed up). */
    Path file() {
        return this.mediaConfig.dir().toAbsolutePath().resolve(DIRECTORY).resolve("online.zip");
    }

    private Parked toParked(final JsonNode value) {
        final Set<UUID> forms = new HashSet<>();
        for (final JsonNode id : value.path(FORMS)) {
            final UUID form = TextRules.uuidOrNull(id.asText());
            if (form != null) {
                forms.add(form);
            }
        }
        final String since = value.path(SINCE).asText(null);
        final Instant started;
        if (since == null) {
            started = null;
        } else {
            started = Instant.parse(since);
        }
        return new Parked(Set.copyOf(forms), value.path(SITE), started);
    }
}
