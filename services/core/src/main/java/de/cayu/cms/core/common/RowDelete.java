package de.cayu.cms.core.common;

import java.util.UUID;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

/** A repository whose rows are deleted by a statement. */
public interface RowDelete<Entity> extends PanacheRepositoryBase<Entity, UUID> {

    /**
     * Deletes the row by a delete statement, not by removing the entity: Hibernate Reactive's entity delete fails when
     * two requests delete at the same time (HR000069); dependent rows go by ON DELETE in the database.
     */
    default Uni<Long> deleteRow(final UUID id) {
        return this.delete("id = ?1", id);
    }
}
