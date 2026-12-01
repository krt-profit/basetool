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

package de.greluc.krt.profit.basetool.frontend.e2e;

import de.greluc.krt.profit.basetool.testsupport.e2e.E2eStackSeed;
import org.jetbrains.annotations.NotNull;

/**
 * Signs the accounts of {@link E2eStackSeed#ACCOUNT_ROLES} in and stores their roles in the
 * backend's {@code user_roles} (REQ-SEC-088), with the passwords {@code realm-export.e2e.json}
 * gives them.
 */
final class E2eUserRoles {

  private E2eUserRoles() {}

  /**
   * Returns the throwaway password {@code realm-export.e2e.json} gives an account.
   *
   * @param username the Keycloak username
   * @return {@code <username>-pw}
   */
  static @NotNull String password(@NotNull String username) {
    return username + "-pw";
  }

  /**
   * Stores every account's roles, so the stack's first browser login already carries them.
   *
   * @param seeder the seeder that signs the accounts in and writes {@code user_roles}
   */
  static void seed(BackendSeeder seeder) {
    E2eStackSeed.ACCOUNT_ROLES.forEach(
        (username, roles) -> seeder.grantStoredRoles(username, password(username), roles));
  }
}
