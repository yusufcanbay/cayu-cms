package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.Form;

@ApplicationScoped
public class FormRepository implements RowDelete<Form> {

    public Uni<List<Form>> listByName() {
        return this.find("order by name").list();
    }

    /** Every form but these (an import keeps the forms that never left the website, see ImportService.Mode); their recipients go with them. */
    public Uni<Long> deleteAllBut(final Set<UUID> kept) {
        if (kept.isEmpty()) {
            return this.deleteAll();
        }
        return this.delete("id not in ?1", kept);
    }

    /** The forms that have neither a recipient nor an endpoint, among these (the forms of a page to publish) — by name. */
    public Uni<List<Form>> listWithoutTargetAmong(final Set<UUID> ids) {
        if (ids.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        return this.find("id in ?1 and recipientEmail is null and id not in (select webhook.formId from FormWebhook webhook) order by name", ids).list();
    }

    /** Which of these ids are forms — made-up ids (spam from a foreign page) are left out. */
    public Uni<Set<UUID>> existingAmong(final Set<UUID> ids) {
        if (ids.isEmpty()) {
            return Uni.createFrom().item(Set.of());
        }
        // any order: a set of ids
        final Uni<List<Form>> forms = this.list("id in ?1", ids);
        return forms.map(found -> found.stream().map(Form::getId).collect(Collectors.toSet()));
    }

    /** All forms but these — the admin does not show the forms of the website online while a new version is worked on. */
    public Uni<List<Form>> listByNameBut(final Set<UUID> hidden) {
        if (hidden.isEmpty()) {
            return this.listByName();
        }
        return this.find("id not in ?1 order by name", hidden).list();
    }
}
