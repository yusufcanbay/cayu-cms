package de.cayu.cms.core.health.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

import io.quarkus.logging.Log;
import io.smallrye.health.api.AsyncHealthCheck;
import io.smallrye.mutiny.Uni;

/** The database answers a small question (how many settings there are) — instead of Quarkus' own check, so all names are CaYu's. */
@Readiness
@ApplicationScoped
public class DatabaseCheck implements AsyncHealthCheck {

    @Inject
    HealthService healthService;

    @Override
    public Uni<HealthCheckResponse> call() {
        final Uni<Long> answered = this.healthService.databaseAnswers();
        return answered
                .map(_ -> HealthCheckResponse.up(HealthPart.DATABASE.key()))
                .onFailure().recoverWithItem(this::unreachable);
    }

    private HealthCheckResponse unreachable(final Throwable failure) {
        // only the kind of error: its message may name the address of the database
        Log.warnf("health: the database does not answer (%s)", failure.getClass().getSimpleName());
        return HealthCheckResponse.named(HealthPart.DATABASE.key()).down().withData(FolderHealth.PROBLEM, HealthProblem.UNREACHABLE.key()).build();
    }
}
