package de.cayu.cms.core.form.control;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.Form;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class FormRepository implements RowDelete<Form> {

    public Uni<List<Form>> listByName() {
        return this.find("order by name").list();
    }
}
