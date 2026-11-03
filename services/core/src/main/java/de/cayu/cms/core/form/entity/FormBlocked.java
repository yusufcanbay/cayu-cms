package de.cayu.cms.core.form.entity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.UuidEntity;

/** How many submissions of a form were held off as spam on one day — just the number, nothing of the sender. */
@Entity
@Table(name = "form_blocked")
public class FormBlocked extends UuidEntity {

    @Column(name = "form_id", nullable = false)
    private UUID formId;

    @Column(nullable = false)
    private LocalDate day;

    @Column(nullable = false)
    private int count;

    public UUID getFormId() { return this.formId; }
    public void setFormId(final UUID formId) { this.formId = formId; }
    public LocalDate getDay() { return this.day; }
    public void setDay(final LocalDate day) { this.day = day; }
    public int getCount() { return this.count; }
    public void setCount(final int count) { this.count = count; }
}
