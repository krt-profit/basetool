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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.NoHoldReason;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipHold;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads what the units of a mission fly today (REQ-TRADE-099). A hangar ship counts with its
 * loadout while its owner is on the roster, and as its type after they left.
 */
@Component
@RequiredArgsConstructor
class FleetBoards {

  private final MissionRouteBoard missions;
  private final ShipTypeRepository shipTypes;
  private final QuantumDriveCatalogue quantumDrives;
  private final ShipOutfitReader outfits;
  private final MissionShipLoadouts loadouts;

  /**
   * Reads the board.
   *
   * @param missionId a mission the caller may see
   * @return the units with their ships
   */
  @NotNull
  @Transactional(readOnly = true)
  public FleetBoard read(@NotNull UUID missionId) {
    List<RouteUnit> units = missions.units(missionId);
    Map<UUID, ShipType> types =
        shipTypes
            .findAllById(
                units.stream().map(RouteUnit::shipTypeId).filter(Objects::nonNull).toList())
            .stream()
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    Map<UUID, ShipOutfit> flownWith = outfitsOf(units);
    Set<UUID> capable = quantumDrives.capableShipTypes();
    return new FleetBoard(
        units.stream()
            .map(unit ->
                shipOf(
                    unit,
                    unit.shipTypeId() == null ? null : types.get(unit.shipTypeId()),
                    unit.hangarShipId() == null ? null : flownWith.get(unit.hangarShipId()),
                    capable))
            .toList());
  }

  @NotNull
  private Map<UUID, ShipOutfit> outfitsOf(@NotNull List<RouteUnit> units) {
    Map<UUID, ShipOutfit> read = new HashMap<>();
    units.stream()
        .filter(RouteUnit::ownerOnRoster)
        .map(RouteUnit::hangarShipId)
        .filter(Objects::nonNull)
        .distinct()
        .gather(Gatherers.windowFixed(ShipOutfitReader.MAX_SHIPS))
        .map(loadouts::choicesFor)
        .map(outfits::read)
        .forEach(read::putAll);
    return read;
  }

  @NotNull
  private static FleetShip shipOf(
      @NotNull RouteUnit unit,
      @Nullable ShipType type,
      @Nullable ShipOutfit outfit,
      @NotNull Set<UUID> capable) {
    if (type == null) {
      return new FleetShip(unit, null, null, null, null, 0, FleetObstacle.NO_SHIP);
    }
    ShipHold hold = outfit == null ? ShipHold.ofType(type) : ShipHold.of(type, outfit.cargo());
    return new FleetShip(
        unit,
        type.getName(),
        type.getNameDe(),
        outfit == null ? null : unit.hangarShipId(),
        outfit == null ? null : valuesOf(hold, outfit.drive()),
        hold.scu(),
        obstacleOf(type, hold, outfit, capable));
  }

  @NotNull
  private static RouteShipValues valuesOf(@NotNull ShipHold hold, @NotNull ShipDrive drive) {
    return new RouteShipValues(
        hold.scu(),
        hold.containerSizes(),
        hold.certainty() == ShipHold.Certainty.ESTIMATED,
        drive instanceof ShipDrive.Known known ? RouteShipDrive.of(known) : null);
  }

  /** The pickers offer a type only; a hangar ship flies whatever became of its type. */
  @Nullable
  private static FleetObstacle obstacleOf(
      @NotNull ShipType type,
      @NotNull ShipHold hold,
      @Nullable ShipOutfit outfit,
      @NotNull Set<UUID> capable) {
    if (type.getVehicleKind() != ShipVehicleKind.SPACESHIP
        || (outfit == null && !OfferedShipTypes.isOffered(type))) {
      return FleetObstacle.NOT_OFFERED;
    }
    if (!capable.contains(type.getId())) {
      return FleetObstacle.NO_QUANTUM_DRIVE;
    }
    NoHoldReason noRoom = hold.reasonOfNoRoom(outfit == null ? null : outfit.cargo());
    return noRoom == null ? null : FleetObstacle.of(noRoom);
  }
}
