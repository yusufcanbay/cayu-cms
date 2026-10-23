package de.cayu.cms.core.navigation.entity;

import de.cayu.cms.core.common.UuidEntity;
import de.cayu.cms.core.content.entity.Page;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Menu entry that links either to a page or to an external URL (exactly one of both, enforced by the DB).
 */
@Entity
@Table(name = "menu_item")
public class MenuItem extends UuidEntity {

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private Menu menu;

    @Column(length = 100, nullable = false)
    private String label;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "page_id")
    private Page page;

    @Column(length = 1000)
    private String url;

    @Column(nullable = false)
    private int position;

    public Menu getMenu() { return this.menu; }
    public void setMenu(final Menu menu) { this.menu = menu; }
    public String getLabel() { return this.label; }
    public void setLabel(final String label) { this.label = label; }
    public Page getPage() { return this.page; }
    public void setPage(final Page page) { this.page = page; }
    public String getUrl() { return this.url; }
    public void setUrl(final String url) { this.url = url; }
    public int getPosition() { return this.position; }
    public void setPosition(final int position) { this.position = position; }
}
