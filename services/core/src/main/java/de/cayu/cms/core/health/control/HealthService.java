package de.cayu.cms.core.health.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.health.SmallRyeHealth;
import io.smallrye.health.SmallRyeHealthReporter;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.health.boundary.HealthDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;

/**
 * The state behind the website, as Docker reads it at /q/health/ready (reachable only inside the server) — and the same for the admin, whose people
 * have no access to the server: database, website folder, media folder, the last build of the website, each with what is wrong.
 */
@ApplicationScoped
public class HealthService {

    /** Names in the answer of /q/health (MicroProfile Health): {"status": "UP", "checks": [{"name", "status", "data"}]}. */
    private static final String UP = "UP";
    private static final String STATUS = "status";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SmallRyeHealthReporter reporter;

    /** A small question to the database: how many settings there are. */
    @WithSession
    Uni<Long> databaseAnswers() {
        return this.siteSettingRepository.count();
    }

    /** The checks of /q/health/ready, in the order of HealthPart. */
    public Uni<HealthDto> report() {
        final Uni<SmallRyeHealth> readiness = this.reporter.getReadinessAsync();
        return readiness.map(this::toDto);
    }

    private HealthDto toDto(final SmallRyeHealth health) {
        final JsonObject payload = health.getPayload();
        final List<HealthDto.Part> parts = new ArrayList<>();
        for (final JsonValue check : payload.getJsonArray("checks")) {
            parts.add(toPart(check.asJsonObject()));
        }
        final List<String> order = Arrays.stream(HealthPart.values()).map(HealthPart::key).toList();
        parts.sort((first, second) -> Integer.compare(order.indexOf(first.name()), order.indexOf(second.name())));
        return new HealthDto(UP.equals(payload.getString(STATUS)), parts);
    }

    private static HealthDto.Part toPart(final JsonObject check) {
        final JsonObject data = check.getJsonObject("data");
        Long freeBytes = null;
        String builtAt = null;
        String problem = null;
        if (data != null) {
            if (data.containsKey(FolderHealth.FREE_BYTES)) {
                freeBytes = data.getJsonNumber(FolderHealth.FREE_BYTES).longValue();
            }
            builtAt = data.getString(BuildCheck.BUILT_AT, null);
            problem = data.getString(FolderHealth.PROBLEM, null);
        }
        return new HealthDto.Part(check.getString("name"), UP.equals(check.getString(STATUS)), freeBytes, builtAt, problem);
    }
}
