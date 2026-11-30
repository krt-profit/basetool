/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Pins the role-set contract of {@link User}: the roles are read through a view and changed only
 * through {@link User#addRole} and {@link User#removeRole}, neither of which moves the counter.
 */
class UserTest {

  @Test
  void rolesChangeOnlyThroughTheMutators_andRemovalMatchesTheCode() {
    User user = new User();
    Role member = role(1L, "KRT_MEMBER");
    Role admin = role(2L, "ADMIN");

    user.addRole(member);
    user.addRole(admin);
    user.removeRole("KRT_MEMBER");

    assertThat(user.getRoles()).containsExactly(admin);
    assertThat(user.getRolesVersion()).isZero();
    assertThatThrownBy(() -> user.getRoles().add(member))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  private static Role role(long id, String code) {
    Role role = new Role();
    role.setId(id);
    role.setCode(code);
    return role;
  }
}
