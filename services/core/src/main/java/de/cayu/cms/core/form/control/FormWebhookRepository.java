package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.form.entity.FormWebhook;

@ApplicationScoped
public class FormWebhookRepository implements RowDelete<FormWebhook> {

    /** The forms whose answers go to a webhook. */
    public Uni<Set<UUID>> formsWithWebhook() {
        // any order: a set of ids
        final Uni<List<FormWebhook>> webhooks = this.listAll();
        return webhooks.map(found -> found.stream().map(FormWebhook::getFormId).collect(Collectors.toSet()));
    }
}
