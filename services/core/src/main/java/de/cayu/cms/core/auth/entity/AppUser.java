package de.cayu.cms.core.auth.entity;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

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
    }

    public void becomeOwner() { this.roles.add(Role.OWNER); }
    public void stopBeingOwner() { this.roles.remove(Role.OWNER); }
    public int getSessionGeneration() { return this.sessionGeneration; }

    /** All sessions of this person end; the next sign-in starts with the new number. */
    public void endSessions() { this.sessionGeneration++; }
}
