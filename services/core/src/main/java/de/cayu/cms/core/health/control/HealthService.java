package de.cayu.cms.core.health.control;

import java.time.Instant;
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
 * have no access to the server: database, website folder, media folder, the last build of the website, each with what is wrong; for the admin and
 * the warnings also what only warns (ServerWatch: disk, backup, the website from outside, its certificate).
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

    @Inject
    ServerWatch serverWatch;

    /** A small question to the database: how many settings there are. */
    @WithSession
    Uni<Long> databaseAnswers() {
        return this.siteSettingRepository.count();
    }

    /** The checks of /q/health/ready and those of ServerWatch, in the order of HealthPart — up only when all are. */
    public Uni<HealthDto> report() {
        final Uni<SmallRyeHealth> readiness = this.reporter.getReadinessAsync();
        return readiness.flatMap(this::withWatch);
    }

    private Uni<HealthDto> withWatch(final SmallRyeHealth health) {
        final Uni<List<HealthDto.Part>> watched = this.serverWatch.parts(Instant.now());
        return watched.map(more -> toDto(health, more));
    }

    private static HealthDto toDto(final SmallRyeHealth health, final List<HealthDto.Part> more) {
        final JsonObject payload = health.getPayload();
        final List<HealthDto.Part> parts = new ArrayList<>();
        for (final JsonValue check : payload.getJsonArray("checks")) {
            parts.add(toPart(check.asJsonObject()));
        }
        parts.addAll(more);
        final List<String> order = Arrays.stream(HealthPart.values()).map(HealthPart::key).toList();
        parts.sort((first, second) -> Integer.compare(order.indexOf(first.name()), order.indexOf(second.name())));
        final boolean up = UP.equals(payload.getString(STATUS)) && more.stream().allMatch(HealthDto.Part::up);
        return new HealthDto(up, parts);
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
        return new HealthDto.Part(check.getString("name"), UP.equals(check.getString(STATUS)), freeBytes, null, builtAt, null, null, problem);
    }
}
