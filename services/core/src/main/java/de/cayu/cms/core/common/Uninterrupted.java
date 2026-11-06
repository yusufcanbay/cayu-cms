package de.cayu.cms.core.common;

import io.smallrye.mutiny.Uni;

/**
 * Work that runs to its end even if the browser gives up on the request. The editor reloads its preview after every change and the browser
 * drops the images it was still loading; the cancel then reached the database lookup while its session was being opened — "No current
 * Mutiny.Session found", "HR000089: Connection is closed", "HR000090: Live transaction" as ERROR in the log, although nothing was wrong.
 * Only for short reads: the answer is thrown away, the lookup just finishes.
 */
public final class Uninterrupted {

    private Uninterrupted() {
    }

    /** A memoized Uni keeps its one subscription upstream when the subscriber below cancels — the lookup finishes, nobody waits for it. */
    public static <T> Uni<T> of(final Uni<T> work) {
        return work.memoize().indefinitely();
    }
}
