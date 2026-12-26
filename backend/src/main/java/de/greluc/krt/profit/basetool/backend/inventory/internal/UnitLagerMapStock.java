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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shows the shared Lager of the caller's org units at a place of the starmap, under the rule of its
 * page (REQ-MAP-020).
 */
@Component
@RequiredArgsConstructor
class UnitLagerMapStock implements MapStockSource {

  /** Who may open the page of the unit's Lager. */
  private static final @Unmodifiable List<String> PAGE_ROLES =
      List.of(Roles.ADMIN, Roles.LOGISTICIAN, Roles.KRT_MEMBER);

  private final InventoryAggregationService lager;
  private final LagerPlaceRepository lagerPlaces;
  private final RequestScopeResolver requestScopeResolver;
  private final AuthHelperService authHelperService;

  @Override
  @NotNull
  public MapStockSection section() {
    return MapStockSection.UNIT_LAGER;
  }

  @Override
  @NotNull
  @Transactional(readOnly = true)
  public MapStockPage read(@NotNull UUID placeId, @NotNull Pageable page) {
    if (!mayOpenPage()) {
      return MapStockPage.EMPTY;
    }
    LagerFilter there = LagerFilter.builder().locationIds(List.of(placeId)).build();
    return authHelperService
        .currentUserId()
        .map(caller ->
            LagerMapStack.page(
                LagerMapStack.ofUnits(lager.unitStacks(there), lager.unitItemStacks(there), caller),
                page,
                requestScopeResolver.currentPin().isEmpty()))
        .orElse(MapStockPage.EMPTY);
  }

  @Override
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<MapStockCount> places() {
    if (!mayOpenPage()) {
      return List.of();
    }
    ScopePredicate scope = requestScopeResolver.currentScopePredicateGranting(Roles.LOGISTICIAN);
    return lagerPlaces.countShared(
        scope.adminAllScope(), scope.activeOrgUnitId(), scope.memberOrgUnitIds());
  }

  private boolean mayOpenPage() {
    return PAGE_ROLES.stream().map(Roles::authority).anyMatch(authHelperService::hasReachableRole);
  }
}
