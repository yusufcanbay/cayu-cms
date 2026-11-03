package de.cayu.cms.core.form.control;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.Form;

@ApplicationScoped
public class FormRepository implements RowDelete<Form> {

    public Uni<List<Form>> listByName() {
        return this.find("order by name").list();
    }
}
