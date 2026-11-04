package de.cayu.cms.core.navigation.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.entity.UuidEntity;

/**
 * Menu entry that links either to a page or to an external URL (exactly one of both, enforced by the DB).
 * A sub entry has the id of the entry above it as parent (main menu only, up to three levels — see MenuItemDto).
 */
@Entity
@Table(name = "menu_item")
public class MenuItem extends UuidEntity {

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private Menu menu;

    /** Label per language view, e.g. {@code {"de": "Leistungen", "en": "Services"}}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode labels;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "page_id")
    private Page page;

    @Column(length = 1000)
    private String url;

    @Column(length = 40)
    private String icon;

    @Column(nullable = false)
    private int position;

    @Column(name = "parent_id")
    private UUID parentId;

    /** Shown as a button (main entries of the main menu only). */
    @Column(nullable = false)
    private boolean button;

    public Menu getMenu() { return this.menu; }
    public void setMenu(final Menu menu) { this.menu = menu; }
    public JsonNode getLabels() { return this.labels; }
    public void setLabels(final JsonNode labels) { this.labels = labels; }
    public Page getPage() { return this.page; }
    public void setPage(final Page page) { this.page = page; }
    public String getUrl() { return this.url; }
    public void setUrl(final String url) { this.url = url; }
    public String getIcon() { return this.icon; }
    public void setIcon(final String icon) { this.icon = icon; }
    public int getPosition() { return this.position; }
    public void setPosition(final int position) { this.position = position; }
    public UUID getParentId() { return this.parentId; }
    public void setParentId(final UUID parentId) { this.parentId = parentId; }
    public boolean isButton() { return this.button; }
    public void setButton(final boolean button) { this.button = button; }
}
