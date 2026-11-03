package de.cayu.cms.core.template.entity;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * An own page template: blocks with their texts, copied from a page ("save as template").
 * {@code content} = {@code {"blocks": [...]}} like a page.
 */
@Entity
@Table(name = "page_template")
public class PageTemplate extends UuidEntity {

    @Column(length = 120, nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode content;

    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public JsonNode getContent() { return this.content; }
    public void setContent(final JsonNode content) { this.content = content; }
}
