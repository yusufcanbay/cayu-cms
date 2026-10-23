package de.cayu.cms.core.auth.entity;

import de.cayu.cms.core.common.UuidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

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

    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public Role getRole() { return this.role; }
    public void setRole(final Role role) { this.role = role; }
}
