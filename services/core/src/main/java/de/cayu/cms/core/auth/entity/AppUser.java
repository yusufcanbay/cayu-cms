package de.cayu.cms.core.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private Role role;

    /** Counted up by "sign out everywhere": sessions carry the number they were started with (see UserIds). */
    @Column(name = "session_generation", nullable = false)
    private int sessionGeneration;

    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public Role getRole() { return this.role; }
    public void setRole(final Role role) { this.role = role; }
    public int getSessionGeneration() { return this.sessionGeneration; }

    /** All sessions of this person end; the next sign-in starts with the new number. */
    public void endSessions() { this.sessionGeneration++; }
}
