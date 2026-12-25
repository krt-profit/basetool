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
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a shared loadout for anyone with its code (REQ-LOADOUT-037, REQ-LOADOUT-038). What is known
 * about how the owner got a part is dropped before anything is resolved or computed.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SharedLoadoutService {

  private static final String NOT_FOUND = SharedLoadoutOpening.NOT_FOUND;

  private final SharedLoadoutOpening opening;
  private final LoadoutShares shares;
  private final LoadoutEquipmentStore store;
  private final ShipLoadoutReader reader;
  private final LoadoutCalculator calculator;
  private final LoadoutCalculationMetrics metrics;
  private final LoadoutDisputes disputes;
  private final LoadoutShareReportRepository reports;

  /**
   * Reads the loadout as it is now.
   *
   * @param code the code as typed; every call costs one lookup
   * @param readerId the reader's {@code app_user.id}
   * @param administrator whether the reader is an administrator, who also sees the owner
   * @return the loadout without its private fields
   * @throws NotFoundException when the code opens no loadout
   */
  public @NotNull SharedLoadoutDto read(
      @Nullable String code, @NotNull UUID readerId, boolean administrator) {
    SharedLoadout shared = opening.open(code, readerId);
    ShipType type = shared.ship().getShipType();
    LoadoutEquipment equipment = store.of(shared.loadout()).withoutProvenance();
    ShipLoadout loadout = reader.read(type, equipment);
    ResolvedLoadout resolved = loadout.resolved();
    boolean dormant = loadout.dormant();
    return new SharedLoadoutDto(
        shared.loadout().getId(),
        Entities.require(shares.shareIdOf(shared.loadout().getId()), NOT_FOUND),
        shared.code().value(),
        shared.loadout().getName(),
        type.getId(),
        type.getName(),
        shared.loadout().getBuildVersion(),
        dormant,
        LoadoutViewMapper.paint(resolved.paint()),
        slots(loadout, equipment),
        dormant ? 0 : resolved.withoutSlot().size(),
        dormant ? null : calculated(type, equipment, resolved),
        administrator ? owner(shared) : null);
  }

  /**
   * Refuses the room of a share that does not run, without reading the loadout.
   *
   * @param shareId the share's id, which only a read with its code tells
   * @throws NotFoundException for an ended share, a loadout's own id and an unknown id alike
   */
  public void requireRunning(@NotNull UUID shareId) {
    if (!shares.runs(shareId)) {
      throw new NotFoundException(NOT_FOUND);
    }
  }

  private static @NotNull List<SharedSlotDto> slots(
      @NotNull ShipLoadout loadout, @NotNull LoadoutEquipment equipment) {
    return new LoadoutViewMapper(loadout.catalogue(), Map.of(), Map.of(), equipment.assignments())
        .slots(loadout.resolved()).stream().map(SharedSlotDto::of).toList();
  }

  private @NotNull SharedCalculationDto calculated(
      @NotNull ShipType type,
      @NotNull LoadoutEquipment equipment,
      @NotNull ResolvedLoadout resolved) {
    return metrics.time(() ->
        new SharedCalculationDto(
            calculator.build(),
            LoadoutCalculator.FORMULA_VERSION,
            disputes.of(type.getId(), calculator.build()),
            calculator.values(type, equipment, resolved, calculator.parts(resolved))));
  }

  private @NotNull SharedLoadoutOwnerDto owner(@NotNull SharedLoadout shared) {
    User owner = shared.ship().getOwner();
    return new SharedLoadoutOwnerDto(
        owner.getId(),
        owner.getEffectiveName(),
        reports.countByLoadoutIdAndClosedAtIsNull(shared.loadout().getId()));
  }
}
