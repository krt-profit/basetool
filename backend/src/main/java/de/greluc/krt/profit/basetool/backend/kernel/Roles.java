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

package de.greluc.krt.profit.basetool.backend.kernel;

import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * Central constants for the bare role codes, identical to {@code Role.code} and to the Spring
 * authority names without the {@code ROLE_} prefix; changing a value is a breaking change.
 *
 * <p>{@link #authority(String)} derives the prefixed Spring-authority form. {@code LOGISTICIAN} and
 * {@code MISSION_MANAGER} are not seeded roles but derived from user flags. Lives in the
 * dependency-leaf {@code support} package (ADR-0047).
 */
public final class Roles {

  /** Non-instantiable static-constant holder. */
  private Roles() {}

  /** Prefix Spring Security authorities carry; {@code hasRole(...)} strips/re-adds it itself. */
  public static final String ROLE_PREFIX = "ROLE_";

  public static final String ADMIN = "ADMIN";
  public static final String KRT_MEMBER = "KRT_MEMBER";
  public static final String BANK_EMPLOYEE = "BANK_EMPLOYEE";
  public static final String BANK_MANAGEMENT = "BANK_MANAGEMENT";

  /** The catalogue curator, who holds {@link Permissions#CATALOGUE_CORRECT} (REQ-SEC-095). */
  public static final String CATALOGUE_CURATOR = "CATALOGUE_CURATOR";

  /** Stored roles that confer bank staff eligibility. */
  public static final Set<String> BANK_STAFF_ROLES = Set.of(BANK_EMPLOYEE, BANK_MANAGEMENT, ADMIN);

  /**
   * The marker authority of an approved account holding no application role (REQ-SEC-053), already
   * {@code ROLE_}-prefixed.
   *
   * <p>Not in the role hierarchy; {@code PendingApprovalAccessFilter} turns it into {@code 403
   * NO_ROLE} before any handler runs.
   */
  public static final String NO_ROLE_MARKER = ROLE_PREFIX + "NO_ROLE";

  /**
   * The lone marker authority of a pending or rejected registration (REQ-SEC-017), already {@code
   * ROLE_}-prefixed.
   *
   * <p>Not in the role hierarchy; {@code PendingApprovalAccessFilter} turns it into {@code 403
   * PENDING_APPROVAL} before any handler runs.
   */
  public static final String PENDING_APPROVAL_MARKER = ROLE_PREFIX + "PENDING_APPROVAL";

  /**
   * The marker authority of a member who holds the stored {@link #ADMIN} role but signed in without
   * a second factor the identity provider attests in the token (REQ-SEC-082); the {@code ADMIN}
   * role and its permissions are withheld for that token.
   *
   * <p>Not {@code ROLE_}-prefixed and not in the role hierarchy, so no {@code hasRole(...)} gate
   * matches it; it only tells the caller's own views that a step-up sign-in restores the role.
   */
  public static final String ADMIN_SECOND_FACTOR_REQUIRED_MARKER = "ADMIN_SECOND_FACTOR_REQUIRED";

  public static final String LOGISTICIAN = "LOGISTICIAN";
  public static final String MISSION_MANAGER = "MISSION_MANAGER";

  /**
   * The role codes that mark an organisation member or above once the hierarchy is applied; the
   * elevated roles are listed because the hierarchy never implies {@link #KRT_MEMBER}.
   */
  public static final Set<String> MEMBER_OR_ABOVE =
      Set.of(ADMIN, MISSION_MANAGER, LOGISTICIAN, KRT_MEMBER);

  /**
   * The only role an acting member holds on the exchange layer, in place of their stored roles
   * (REQ-XCH-009).
   */
  public static final String EXCHANGE_MEMBER = "EXCHANGE_MEMBER";

  /**
   * Prefix of the authorities that carry the capabilities relayed for an exchange request, followed
   * by the capability's OAuth scope (REQ-XCH-004).
   */
  public static final String EXCHANGE_CAPABILITY_PREFIX = "XCH_CAPABILITY:";

  /**
   * The marker authority an acting member carries on the exchange layer when their stored roles
   * include {@link #KRT_MEMBER}, so their memberships confer their reach there too (REQ-SEC-015,
   * REQ-XCH-009). It is not a role: no {@code hasRole(...)} gate matches it.
   */
  public static final String EXCHANGE_KRT_MEMBER_MARKER = "XCH_KRT_MEMBER";

  /**
   * Returns the {@code ROLE_}-prefixed Spring-authority form of a bare role code, for call sites
   * that cannot use the {@code hasRole(...)} shorthand.
   *
   * @param code a bare role code, e.g. {@link #ADMIN}
   * @return the prefixed authority, e.g. {@code "ROLE_ADMIN"}
   */
  @NotNull
  public static String authority(String code) {
    return ROLE_PREFIX + code;
  }

  /** Compile-time {@code @PreAuthorize} SpEL expression for the {@code hasRole('ADMIN')} gate. */
  public static final String HAS_ROLE_ADMIN = "hasRole('" + ADMIN + "')";

  /**
   * Single-role {@code hasRole('BANK_MANAGEMENT')} gate; a compile-time constant like {@link
   * #HAS_ROLE_ADMIN}.
   */
  public static final String HAS_ROLE_BANK_MANAGEMENT = "hasRole('" + BANK_MANAGEMENT + "')";

  /**
   * Single-role {@code hasRole('BANK_EMPLOYEE')} gate; a compile-time constant like {@link
   * #HAS_ROLE_ADMIN}.
   */
  public static final String HAS_ROLE_BANK_EMPLOYEE = "hasRole('" + BANK_EMPLOYEE + "')";

  /**
   * Single-role {@code hasRole('KRT_MEMBER')} gate; a compile-time constant like {@link
   * #HAS_ROLE_ADMIN}.
   */
  public static final String HAS_ROLE_KRT_MEMBER = "hasRole('" + KRT_MEMBER + "')";

  /**
   * Single-role {@code hasRole('MISSION_MANAGER')} gate; a compile-time constant like {@link
   * #HAS_ROLE_ADMIN}.
   */
  public static final String HAS_ROLE_MISSION_MANAGER = "hasRole('" + MISSION_MANAGER + "')";

  /**
   * The catalogue upkeep gate (REQ-SEC-095): {@code CATALOGUE_CORRECT} or {@code ROLE_ADMIN}; a
   * compile-time constant like {@link #HAS_ROLE_ADMIN}.
   */
  public static final String CAN_CORRECT_CATALOGUE =
      "hasAnyAuthority('" + Permissions.CATALOGUE_CORRECT + "','" + ROLE_PREFIX + ADMIN + "')";
}
