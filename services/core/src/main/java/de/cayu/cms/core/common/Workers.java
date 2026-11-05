package de.cayu.cms.core.common;

import java.util.function.Function;
import java.util.function.Supplier;

import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;

/**
 * Blocking work (files, images, ZIPs, the network) runs on a worker thread — never on the Vert.x thread of a request. Afterwards the chain goes back
 * to the caller's Vert.x context: a request's database session lives there, and Hibernate Reactive refuses to use it on any other thread. Without a
 * Vert.x context (a scheduled run, a test) the chain simply stays on the worker.
 */
public final class Workers {

    private Workers() {
    }

    /** The work on a worker thread, its result back on the context of the caller (taken now, when the chain is built). */
    public static <T> Uni<T> blocking(final Supplier<T> work) {
        return blocking(Vertx.currentContext(), work);
    }

    /** Like {@link #blocking(Supplier)}, back on a context taken earlier (e.g. at the start of a long import, for each of its steps). */
    public static <T> Uni<T> blocking(final Context context, final Supplier<T> work) {
        final Uni<T> done = Uni.createFrom().item(work).runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
        return backTo(context, done);
    }

    /** A blocking step after something loaded (in a database session): the step on a worker thread, then back on the caller's context. */
    public static <T, R> Uni<R> then(final Uni<T> loaded, final Function<T, R> work) {
        final Context context = Vertx.currentContext();
        final Uni<R> done = loaded.emitOn(Infrastructure.getDefaultWorkerPool()).map(work);
        return backTo(context, done);
    }

    private static <T> Uni<T> backTo(final Context context, final Uni<T> done) {
        if (context == null) {
            return done;
        }
        return done.emitOn(runnable -> context.runOnContext(ignored -> runnable.run()));
    }
}
