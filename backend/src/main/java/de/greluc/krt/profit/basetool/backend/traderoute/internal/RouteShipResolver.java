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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns the ship list of a request into the ships that fly (REQ-TRADE-017, REQ-TRADE-018). A hangar
 * ship of another member answers like one that does not exist.
 */
@Component
@RequiredArgsConstructor
class RouteShipResolver {

  private final ShipTypeRepository shipTypes;
  private final ShipRepository hangarShips;
  private final QuantumDriveCatalogue quantumDrives;

  /**
   * Resolves the ship list.
   *
   * @param entries the entries of a validated request
   * @param memberId the member who asks
   * @return one ship per ship that flies, in the order of the entries
   * @throws TradeRouteProblemException when an id names nothing the member may use
   * @throws BadRequestException when a ship cannot fly a trade route or keeps too much free
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  List<RouteShip> resolve(@NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    Map<UUID, QuantumDriveSupport> supportByType = new HashMap<>();
    List<RouteShip> ships = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      ShipType type = typeOf(entry, "/ships/" + index, memberId);
      QuantumDriveSupport support =
          supportByType.computeIfAbsent(type.getId(), _ -> quantumDrives.supportOf(type));
      ships.addAll(
          Collections.nCopies(entry.ships(), ship(entry, "/ships/" + index, type, support)));
    }
    return List.copyOf(ships);
  }

  @NotNull
  private ShipType typeOf(
      @NotNull RouteShipEntry entry, @NotNull String pointer, @NotNull UUID memberId) {
    ShipType type =
        entry.hangarShipId() == null
            ? offeredType(Objects.requireNonNull(entry.shipTypeId()), pointer + "/shipTypeId")
            : typeOfOwnShip(entry.hangarShipId(), pointer + "/hangarShipId", memberId);
    requireSpaceship(type);
    return type;
  }

  @NotNull
  private RouteShip ship(
      @NotNull RouteShipEntry entry,
      @NotNull String pointer,
      @NotNull ShipType type,
      @NotNull QuantumDriveSupport support) {
    if (support == QuantumDriveSupport.NONE) {
      throw new BadRequestException("error.traderoute.ship.noQuantumDrive");
    }
    UUID driveId = entry.quantumDriveId();
    if (driveId != null && !quantumDrives.isQuantumDrive(driveId)) {
      throw TradeRouteProblemException.unknownReference(
          "error.traderoute.unknown.quantumDrive", pointer + "/quantumDriveId", driveId);
    }
    int capacity = capacityOf(type);
    if (capacity == 0) {
      throw new BadRequestException("error.traderoute.ship.noCargo");
    }
    if (entry.reservedScu() > capacity) {
      throw new BadRequestException("error.traderoute.ship.reserveAboveCapacity");
    }
    return new RouteShip(
        type.getId(),
        entry.hangarShipId(),
        capacity,
        entry.reservedScu(),
        entry.startingCapital(),
        driveId,
        driveId != null || support == QuantumDriveSupport.KNOWN_PORT);
  }

  @NotNull
  private ShipType offeredType(@NotNull UUID shipTypeId, @NotNull String pointer) {
    ShipType type =
        shipTypes
            .findById(shipTypeId)
            .orElseThrow(() ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.shipType", pointer, shipTypeId));
    if (!OfferedShipTypes.isOffered(type)) {
      throw new BadRequestException("error.traderoute.ship.notOffered");
    }
    return type;
  }

  @NotNull
  private ShipType typeOfOwnShip(
      @NotNull UUID shipId, @NotNull String pointer, @NotNull UUID memberId) {
    return Optional.of(shipId)
        .filter(id -> hangarShips.existsByIdAndOwnerId(id, memberId))
        .flatMap(hangarShips::findById)
        .map(Ship::getShipType)
        .orElseThrow(() ->
            TradeRouteProblemException.unknownReference(
                "error.traderoute.unknown.hangarShip", pointer, shipId));
  }

  private static void requireSpaceship(@NotNull ShipType type) {
    if (type.getVehicleKind() != ShipVehicleKind.SPACESHIP) {
      throw new BadRequestException("error.traderoute.ship.noSpaceship");
    }
  }

  /**
   * Returns the whole SCU a ship type carries. UEX lists a pure mining ship's ore hold as its
   * cargo, so such a type counts as carrying none.
   */
  private static int capacityOf(@NotNull ShipType type) {
    BigDecimal scu = type.getScu();
    boolean oreOnly =
        Boolean.TRUE.equals(type.getIsMining()) && !Boolean.TRUE.equals(type.getIsCargo());
    return scu == null || oreOnly ? 0 : scu.setScale(0, RoundingMode.DOWN).intValueExact();
  }
}
