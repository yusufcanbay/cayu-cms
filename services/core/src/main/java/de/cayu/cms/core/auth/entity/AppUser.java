package de.cayu.cms.core.auth.entity;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * A person who may sign in (with passkeys only). The WebAuthn user name is the id — no personal data on devices.
 */
@Entity
@Table(name = "app_user")
public class AppUser extends UuidEntity {

    @Column(length = 100, nullable = false)
    private String name;

    /** ADMIN or EDITOR, the owner OWNER as well (table user_role) — few per person, loaded with them. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 10, nullable = false)
    private Set<Role> roles = EnumSet.noneOf(Role.class);

    /**
     * The pages at the top of this person's areas (table user_area) — empty: the whole website. A page deleted stays in here (V2), so the person does
     * not get the whole website with it. Only for the editorial team; see AreaService for what belongs to an area.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_area", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "page_id", nullable = false)
    private Set<UUID> areaPages = new HashSet<>();

    /**
     * Rights per category of dates (ticket #32): only the dates of these; none = all dates (or none with areas, see EventRights). A category deleted
     * stays in here, as with the areas.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_event_category", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "category_id", nullable = false)
    private Set<UUID> eventCategories = new HashSet<>();

    /** Counted up by "sign out everywhere": sessions carry the number they were started with (see UserIds). */
    @Column(name = "session_generation", nullable = false)
    private int sessionGeneration;

    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public Set<Role> getRoles() { return Collections.unmodifiableSet(this.roles); }
    public boolean isAdmin() { return this.roles.contains(Role.ADMIN); }
    public boolean isOwner() { return this.roles.contains(Role.OWNER); }

    /** ADMIN or EDITOR — what the admin shows and chooses. */
    public Role getMainRole() {
        if (this.isAdmin()) {
            return Role.ADMIN;
        }
        return Role.EDITOR;
    }

    /** ADMIN or EDITOR instead of the one before; OWNER stays. */
    public void setMainRole(final Role role) {
        if (!Role.MAIN.contains(role)) {
            throw new IllegalArgumentException("main role is ADMIN or EDITOR, not " + role);
        }
        this.roles.removeAll(Role.MAIN);
        this.roles.add(role);
        if (role == Role.ADMIN) {
            // an admin has the whole website and reviews anyway: areas and REVIEWER only concern the editorial team
            this.areaPages.clear();
            this.eventCategories.clear();
            this.roles.remove(Role.REVIEWER);
        }
    }

    public Set<UUID> getAreaPages() { return Collections.unmodifiableSet(this.areaPages); }

    /** Other areas instead of the ones before (none: the whole website). */
    public void setAreaPages(final Set<UUID> pages) {
        this.areaPages.clear();
        this.areaPages.addAll(pages);
    }

    public Set<UUID> getEventCategories() { return Collections.unmodifiableSet(this.eventCategories); }

    /** Other categories of dates instead of the ones before (none: all dates). */
    public void setEventCategories(final Set<UUID> categories) {
        this.eventCategories.clear();
        this.eventCategories.addAll(categories);
    }

    public boolean isReviewer() { return this.roles.contains(Role.REVIEWER); }

    /** May review (REVIEWER, ticket #8) or not. */
    public void setReviewer(final boolean reviewer) {
        if (reviewer) {
            this.roles.add(Role.REVIEWER);
        } else {
            this.roles.remove(Role.REVIEWER);
        }
    }

    public void becomeOwner() { this.roles.add(Role.OWNER); }
    public void stopBeingOwner() { this.roles.remove(Role.OWNER); }
    public int getSessionGeneration() { return this.sessionGeneration; }

    /** All sessions of this person end; the next sign-in starts with the new number. */
    public void endSessions() { this.sessionGeneration++; }
}
