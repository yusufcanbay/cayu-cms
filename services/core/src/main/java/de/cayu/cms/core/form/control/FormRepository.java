package de.cayu.cms.core.form.control;

import de.cayu.cms.core.form.entity.Form;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class FormRepository implements PanacheRepositoryBase<Form, UUID> {
}
