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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.scope.api.AccessGateService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Decides who reads, adds and changes unit routes. Every answer follows the caller's active org
 * unit (REQ-TRADE-094, REQ-TRADE-095, REQ-ORG-032).
 */
@Component
@RequiredArgsConstructor
public class UnitRouteAccess {

  private final AccessGateService gate;
  private final RequestScopeResolver scope;
  private final OrgUnitMembershipRepository memberships;

  /**
   * Finds the units whose routes the caller reads: their own, those below a leadership seat and
   * those their Mission Manager grant covers.
   *
   * @return the scope
   */
  @NotNull
  ScopePredicate readable() {
    return scope.currentScopePredicateGranting(Roles.MISSION_MANAGER);
  }

  /**
   * Whether the caller reads the routes of a unit.
   *
   * @param unitId the unit
   * @return {@code true} when the unit is in the caller's scope
   */
  public boolean canRead(@NotNull UUID unitId) {
    return readable().permits(unitId);
  }

  /**
   * Whether the caller reads a unit route.
   *
   * @param route the route
   * @return {@code true} when its unit is in the caller's scope
   */
  boolean canRead(@NotNull UnitRoute route) {
    return canRead(route.getOwningOrgUnit().getId());
  }

  /**
   * Resolves what the caller may change.
   *
   * @param memberId the caller
   * @return the caller's rights
   */
  @NotNull
  Rights rightsOf(@NotNull UUID memberId) {
    return new Rights(
        memberId, scope.narrowToPin(memberships.findActiveOrgUnitIdsByUserId(memberId)));
  }

  private boolean managesAll(@NotNull UUID unitId) {
    return gate.canActAsOfficerIn(unitId) || gate.canManageMissionsOf(unitId);
  }

  /** What one caller may change. */
  @RequiredArgsConstructor
  final class Rights {

    private final UUID memberId;
    private final Set<UUID> memberUnits;

    /**
     * Whether the caller may add a route to a unit.
     *
     * @param unitId the unit
     * @return {@code true} for a member, an officer and a Mission Manager of the unit
     */
    boolean mayAdd(@NotNull UUID unitId) {
      return memberUnits.contains(unitId) || managesAll(unitId);
    }

    /**
     * Whether the caller may change a route.
     *
     * @param unitId the route's unit
     * @param contributorId who added it, or {@code null} when the account is gone
     * @return {@code true} for an officer and a Mission Manager of the unit, and for the
     *     contributor while a member of it
     */
    boolean mayChange(@NotNull UUID unitId, @Nullable UUID contributorId) {
      return (isOwn(contributorId) && memberUnits.contains(unitId)) || managesAll(unitId);
    }

    /**
     * Whether the caller added a route.
     *
     * @param contributorId who added it, or {@code null} when the account is gone
     * @return {@code true} for the caller's own route
     */
    boolean isOwn(@Nullable UUID contributorId) {
      return memberId.equals(contributorId);
    }
  }
}
