package de.cayu.cms.core.navigation.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;

@ApplicationScoped
public class MenuItemRepository implements PanacheRepositoryBase<MenuItem, UUID> {

    public Uni<List<MenuItem>> findByMenu(final Menu menu) {
        return this.find("from MenuItem m left join fetch m.page where m.menu = ?1 order by m.position", menu).list();
    }

    /** All entries of all menus with their pages, menu by menu in order. */
    public Uni<List<MenuItem>> listWithPages() {
        return this.find("from MenuItem m left join fetch m.page order by m.menu, m.position").list();
    }

    public Uni<Long> deleteByMenu(final Menu menu) {
        return this.delete("menu", menu);
    }
}
