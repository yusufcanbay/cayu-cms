package de.cayu.cms.core.event.entity;

import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.UuidEntity;

/** A category of dates ("Ferien", "Eltern", "Sport") — the calendar filters by it, the block "Termine" shows some, editors may get some. */
@Entity
@Table(name = "event_category")
public class EventCategory extends UuidEntity {

    /** Where it stands in lists (0 first). */
    @Column(nullable = false)
    private int position;

    /** Key = language view, e.g. {@code "de"}, {@code "de-x-easy"}. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_category_translation", joinColumns = @JoinColumn(name = "category_id"))
    @MapKeyColumn(name = "language", length = 20)
    @Column(name = "name", nullable = false, length = 100)
    private Map<String, String> names = new HashMap<>();

    public int getPosition() { return this.position; }
    public void setPosition(final int position) { this.position = position; }
    public Map<String, String> getNames() { return this.names; }

    /** Other names instead of the ones before. */
    public void setNames(final Map<String, String> names) {
        this.names.clear();
        this.names.putAll(names);
    }
}
