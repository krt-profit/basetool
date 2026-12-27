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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's side of the concept-ship marks one catalogue trigger moved (REQ-P4K-081,
 * REQ-HANGAR-006): a type that becomes a concept ship sets its ships stored {@code IN_GAME} or
 * {@code UNKNOWN} to {@code PLEDGE} and clears their fitted marks, each changed ship recorded as
 * {@code HANGAR_SHIP_UPDATED}, its ships lose their active loadout mark (REQ-LOADOUT-019) and leave
 * the units of unfinished missions; a type that becomes flight ready again changes no ship. A
 * loaner of such a type is left to the reconciler, which ends it. {@link HangarCatalogueLoaners}
 * tells the holders once per trigger, and {@link HangarTypeStatusLiveSync} refreshes the unit
 * overviews.
 */
@Component
@RequiredArgsConstructor
public class HangarConceptMarks implements ShipTypeStatusObserver {

  /** The {@code cause} detail of a ship change a concept mark made. */
  static final String CAUSE_CONCEPT_MARK = "CONCEPT_MARK";

  private final ShipRepository shipRepository;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final ShipLoadoutObserver shipLoadoutObserver;
  private final AuditRecorder auditRecorder;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull List<ShipTypeStatusChange> changes) {
    List<UUID> conceptTypes =
        changes.stream()
            .filter(ShipTypeStatusChange::becameConceptShip)
            .map(ShipTypeStatusChange::shipTypeId)
            .toList();
    if (conceptTypes.isEmpty()) {
      return Map.of();
    }
    Map<UUID, List<Ship>> shipsByType =
        shipRepository.lockAllByShipTypeIds(conceptTypes).stream()
            .filter(ship -> !ship.isLoaner())
            .collect(Collectors.groupingBy(ship -> ship.getShipType().getId()));
    shipLeavesMissionsObserver.lockUnitsOf(
        shipsByType.values().stream().flatMap(List::stream).map(Ship::getId).toList());
    Map<UUID, ConceptMarkShipCounts> counts = new HashMap<>();
    for (UUID type : conceptTypes) {
      List<Ship> ships = shipsByType.get(type);
      if (ships != null) {
        counts.put(type, markConcept(ships));
      }
    }
    return Map.copyOf(counts);
  }

  /**
   * Brings the locked ships of a type that became a concept ship in line with it: stored {@code
   * PLEDGE}, not fitted and out of every unfinished mission. The origin lock stays as it is, so the
   * origin is editable again once the type is flight ready.
   *
   * @param ships the type's ships, locked, without its loaners
   * @return how many ships were set to {@code PLEDGE} and how many lost their fitted mark
   */
  @NotNull
  private ConceptMarkShipCounts markConcept(@NotNull List<Ship> ships) {
    final List<UUID> shipIds = ships.stream().map(Ship::getId).toList();
    final Map<UUID, ShipLoadoutCount> loadouts = shipLoadoutObserver.becameConceptShips(shipIds);
    int setToPledge = 0;
    int fittedCleared = 0;
    for (Ship ship : ships) {
      List<String> changed = new ArrayList<>(2);
      if (setsToPledge(ship.getOrigin())) {
        ship.setOrigin(ShipOrigin.PLEDGE);
        changed.add("origin");
        setToPledge++;
      }
      if (ship.isFitted()) {
        ship.setFitted(false);
        changed.add("fitted");
        fittedCleared++;
      }
      ShipLoadoutCount concerned = loadouts.getOrDefault(ship.getId(), ShipLoadoutCount.NONE);
      if (!changed.isEmpty() || concerned.activeMarks() > 0) {
        auditRecorder.record(
            HangarAuditEventType.HANGAR_SHIP_UPDATED,
            ship.getId(),
            ship.getShipType().getName(),
            ship.getOwner().getId(),
            LoadoutAuditMarks.of(
                concerned,
                AuditDetails.of("changed", String.join(",", changed))
                    .with("cause", CAUSE_CONCEPT_MARK)));
      }
    }
    shipLeavesMissionsObserver.shipsLeave(shipIds, ShipLeaveCause.NOT_FLIGHT_READY);
    return new ConceptMarkShipCounts(setToPledge, fittedCleared);
  }

  /**
   * Whether a concept mark sets a ship of this stored origin to {@code PLEDGE}.
   *
   * @param origin the ship's stored origin
   * @return {@code true} for {@code IN_GAME} and {@code UNKNOWN}
   */
  private static boolean setsToPledge(@NotNull ShipOrigin origin) {
    return switch (origin) {
      case IN_GAME, UNKNOWN -> true;
      case PLEDGE, LOANER -> false;
    };
  }
}
