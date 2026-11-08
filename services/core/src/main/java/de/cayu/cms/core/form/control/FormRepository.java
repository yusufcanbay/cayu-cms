package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Set;
import java.util.UUID;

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

    /** All forms but these — the admin does not show the forms of the website online while a new version is worked on. */
    public Uni<List<Form>> listByNameBut(final Set<UUID> hidden) {
        if (hidden.isEmpty()) {
            return this.listByName();
        }
        return this.find("id not in ?1 order by name", hidden).list();
    }
}
