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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes what the slots of a ship add up to, on the one resolution of a loadout (REQ-LCALC-005,
 * REQ-LCALC-007). It writes nothing and records no audit event.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class LoadoutCalculationService {

  private final LoadoutShips ships;
  private final ShipLoadoutReader reader;
  private final LoadoutCalculator calculator;
  private final LoadoutDisputes disputes;
  private final LoadoutCalculationMetrics metrics;

  /**
   * Computes the slots of a ship as the member holds them at present, unsaved changes included. An
   * entry the fit rule refuses counts as the factory part.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the slots the member sets, with who fires the assigned mounts
   * @return the values, without them for a ship whose type carries no loadouts
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the catalogue lacks a named item, a slot is named twice or
   *     a quality is not allowed
   */
  public @NotNull LoadoutCalculationDto calculate(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCalculationRequest request) {
    return metrics.time(() -> {
      Ship ship = ships.held(userId, shipId);
      ShipType type = ship.getShipType();
      if (!ships.carriesLoadouts(ship)) {
        return new LoadoutCalculationDto(
            shipId,
            type.getId(),
            calculator.build(),
            LoadoutCalculator.FORMULA_VERSION,
            true,
            List.of(),
            List.of(),
            Set.of(),
            null);
      }
      LoadoutEquipment equipment =
          LoadoutRequests.assembled(request.entries(), request.assignments(), null);
      ResolvedLoadout resolved = reader.readCarrying(type, equipment).resolved();
      List<CountedPart> parts = calculator.parts(resolved);
      String build = calculator.build();
      return new LoadoutCalculationDto(
          shipId,
          type.getId(),
          build,
          LoadoutCalculator.FORMULA_VERSION,
          false,
          standIns(resolved),
          parts.stream().filter(CountedPart::blueprintUnknown).map(CountedPart::named).toList(),
          disputes.of(type.getId(), build),
          calculator.values(type, equipment, resolved, parts));
    });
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
        named.add(slot.named());
      }
    });
    resolved.withoutSlot().forEach(entry -> named.add(new SlotPartDto(entry.slot(), null)));
    return named;
  }
}
