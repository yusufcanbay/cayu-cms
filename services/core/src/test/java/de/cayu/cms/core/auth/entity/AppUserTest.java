package de.cayu.cms.core.auth.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The roles of a person: one main role (ADMIN or EDITOR) — OWNER comes on top and stays when the main role changes. */
class AppUserTest {

    @Test
    void mainRoleReplacesTheOtherAndKeepsTheOwner() {
        final AppUser user = new AppUser();
        user.setMainRole(Role.ADMIN);
        user.becomeOwner();
        assertThat(user.getRoles()).containsExactlyInAnyOrder(Role.ADMIN, Role.OWNER);

        user.setMainRole(Role.EDITOR);
        assertThat(user.getRoles()).containsExactlyInAnyOrder(Role.EDITOR, Role.OWNER);
        assertThat(user.getMainRole()).isEqualTo(Role.EDITOR);
        assertThat(user.isAdmin()).isFalse();

        user.stopBeingOwner();
        assertThat(user.isOwner()).isFalse();
    }

    @Test
    void ownerIsNotAMainRole() {
        final AppUser user = new AppUser();
        assertThatThrownBy(() -> user.setMainRole(Role.OWNER)).isInstanceOf(IllegalArgumentException.class);
    }
}
