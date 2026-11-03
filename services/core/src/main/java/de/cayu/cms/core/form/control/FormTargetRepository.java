package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.FormTarget;

@ApplicationScoped
public class FormTargetRepository implements RowDelete<FormTarget> {

    /** The targets of a form, oldest first. */
    public Uni<List<FormTarget>> ofForm(final UUID formId) {
        return this.find("formId = ?1 order by dateCreated, id", formId).list();
    }

    /** The target — only if it belongs to this form. */
    public Uni<FormTarget> ofForm(final UUID formId, final UUID targetId) {
        return this.find("id = ?1 and formId = ?2", targetId, formId).firstResult();
    }

    /** The targets of all forms, oldest first. */
    public Uni<List<FormTarget>> listOldestFirst() {
        return this.find("order by dateCreated, id").list();
    }
}
