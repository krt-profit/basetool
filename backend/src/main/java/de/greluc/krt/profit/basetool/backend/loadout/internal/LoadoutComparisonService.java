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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes what a loadout on view is compared with (REQ-LCALC-008). It writes nothing and records
 * no audit event.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutComparisonService {

  /** The most loadouts one answer offers. */
  private static final int MAX_OFFERED = 200;

  private final LoadoutShips ships;
  private final LoadoutRepository loadouts;
  private final LoadoutEquipmentStore store;
  private final ShipLoadoutReader reader;
  private final LoadoutCalculator calculator;
  private final LoadoutCalculationMetrics metrics;

  /**
   * Lists the member's stored loadouts of the type of one of their ships.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the loadouts, those of the ship first, then by name
   * @throws NotFoundException when the member has no such ship
   */
  public @NotNull @Unmodifiable List<ComparableLoadoutDto> comparable(
      @NotNull UUID userId, @NotNull UUID shipId) {
    ShipType type = ships.held(userId, shipId).getShipType();
    return List.copyOf(
        loadouts.findComparable(userId, type.getId(), shipId, Limit.of(MAX_OFFERED)));
  }

  /**
   * Computes the basis at the weapon assignment of the loadout on view, so a difference comes from
   * parts and quality alone.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship of the loadout on view
   * @param request the basis and the loadout on view
   * @return the values of the basis
   * @throws NotFoundException when the member has no such ship, or no such loadout of its type; the
   *     answer does not tell another type from another member
   * @throws LoadoutRefusedException when the ship's type carries no loadouts, the catalogue lacks a
   *     named item, a slot is named twice or a quality is not allowed
   */
  public @NotNull LoadoutValuesDto values(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutComparisonRequest request) {
    return metrics.time(() -> {
      ShipType type = ships.heldCarrying(userId, shipId).getShipType();
      LoadoutEquipment onView =
          LoadoutRequests.assembled(request.entries(), request.assignments(), null);
      LoadoutEquipment basis = basis(userId, type.getId(), request, onView);
      ResolvedLoadout resolved = reader.read(type, basis).resolved();
      return calculator.values(type, basis, resolved, calculator.parts(resolved));
    });
  }

  private @NotNull LoadoutEquipment basis(
      @NotNull UUID userId,
      @NotNull UUID shipTypeId,
      @NotNull LoadoutComparisonRequest request,
      @NotNull LoadoutEquipment onView) {
    return switch (request.basis()) {
      case DEFAULT -> onView.withEntries(LoadoutEquipment.NONE.entries());
      case WITHOUT_QUALITY -> onView.withoutProvenance();
      case LOADOUT -> {
        Loadout stored =
            Entities.require(
                loadouts.findHeldOfType(request.loadoutId(), userId, shipTypeId),
                LoadoutService.LOADOUT_NOT_FOUND);
        yield onView.withEntries(store.of(stored).entries());
      }
    };
  }
}
