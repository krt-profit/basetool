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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes what the slots of a ship add up to, on the one resolution of a loadout (REQ-LCALC-005,
 * REQ-LCALC-007). It writes nothing and records no audit event.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutCalculationService {

  /** The version of p4kx's formula contract every value follows (REQ-LCALC-002). */
  static final int FORMULA_VERSION = 2;

  private final LoadoutShips ships;
  private final LoadoutEquipmentRules rules;
  private final CountedParts countedParts;
  private final CatalogueFreshnessReader catalogueFreshness;
  private final LoadoutCalculationMetrics metrics;

  /**
   * Computes the slots of a ship as the member holds them at present, unsaved changes included. An
   * entry the fit rule refuses counts as the factory part.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the slots the member sets
   * @return the values, without them for a ship whose type carries no loadouts
   * @throws NotFoundException when the member has no such ship, or the catalogue no such item
   * @throws BadRequestException when two entries name the same slot
   * @throws LoadoutRefusedException when a quality names no recipe position
   */
  public @NotNull LoadoutCalculationDto calculate(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCalculationRequest request) {
    return metrics.time(() -> {
      Ship ship = ships.held(userId, shipId);
      ShipType type = ship.getShipType();
      if (!ships.carriesLoadouts(ship)) {
        return new LoadoutCalculationDto(
            shipId, type.getId(), build(), FORMULA_VERSION, true, List.of(), List.of(), null);
      }
      LoadoutEquipment equipment =
          LoadoutEquipment.of(
              request.entries().stream().map(LoadoutRequests::entry).toList(), List.of(), null);
      ResolvedLoadout resolved =
          LoadoutResolver.resolve(
              type.getId(), equipment, rules.catalogueOf(type.getId(), equipment));
      List<CountedPart> parts = countedParts.of(resolved);
      return new LoadoutCalculationDto(
          shipId,
          type.getId(),
          build(),
          FORMULA_VERSION,
          false,
          standIns(resolved),
          parts.stream().filter(CountedPart::blueprintUnknown).map(CountedPart::named).toList(),
          new LoadoutValuesDto(
              DamageValues.of(parts),
              DefenceValues.of(parts, type.getHealth()),
              ResourceValues.of(parts, type.getPowerPools()),
              TravelValues.of(parts)));
    });
  }

  private @Nullable String build() {
    return catalogueFreshness.latestApplied().map(CatalogueFreshness::buildVersion).orElse(null);
  }

  /**
   * Lists the slots whose entry does not hold.
   *
   * @param resolved the resolved loadout
   * @return the slots with the factory part that counts there, in game order, then the slots the
   *     ship no longer has
   */
  private static @NotNull List<SlotPartDto> standIns(@NotNull ResolvedLoadout resolved) {
    List<SlotPartDto> named = new ArrayList<>();
    resolved.walk(slot -> {
      if (slot.origin() == PartOrigin.STAND_IN) {
        named.add(new SlotPartDto(slot.path(), LoadoutPartDto.ofNullable(slot.item())));
      }
    });
    resolved.withoutSlot().forEach(entry -> named.add(new SlotPartDto(entry.slot(), null)));
    return named;
  }
}
