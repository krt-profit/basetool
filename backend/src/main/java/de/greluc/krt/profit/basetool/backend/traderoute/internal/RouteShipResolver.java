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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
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
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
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
import org.jetbrains.annotations.Nullable;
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
  private final ShipDrives shipDrives;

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
  List<FlyingShip> resolve(@NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    Map<UUID, QuantumDriveSupport> supportByType = new HashMap<>();
    List<ShipType> types = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      ShipType type = typeOf(entries.get(index), pointerTo(index), memberId);
      requireQuantumDrive(
          supportByType.computeIfAbsent(type.getId(), _ -> quantumDrives.supportOf(type)));
      types.add(type);
    }
    List<ShipDrive> drives = effectiveDrives(entries, types);
    List<FlyingShip> ships = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      QuantumDrive drive = valuesOf(drives.get(index), entry, pointerTo(index));
      ships.addAll(Collections.nCopies(entry.ships(), ship(entry, types.get(index), drive)));
    }
    return List.copyOf(ships);
  }

  @NotNull
  private List<ShipDrive> effectiveDrives(
      @NotNull List<RouteShipEntry> entries, @NotNull List<ShipType> types) {
    List<ShipDriveQuery> queries = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      queries.add(
          new ShipDriveQuery(
              types.get(index).getId(), entry.hangarShipId(), entry.quantumDriveId()));
    }
    return shipDrives.effectiveOf(queries);
  }

  @Nullable
  private static QuantumDrive valuesOf(
      @NotNull ShipDrive drive, @NotNull RouteShipEntry entry, @NotNull String pointer) {
    return switch (drive) {
      case ShipDrive.Known known -> known.values();
      case ShipDrive.Unknown() -> null;
      case ShipDrive.Refused(DriveRefusal refusal) ->
          throw switch (refusal) {
            case NO_QUANTUM_DRIVE ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.quantumDrive",
                    pointer + "/quantumDriveId",
                    Objects.requireNonNull(entry.quantumDriveId()));
            case NOT_OFFERED -> new BadRequestException("error.traderoute.ship.driveNotOffered");
            case DOES_NOT_FIT -> new BadRequestException("error.traderoute.ship.driveDoesNotFit");
          };
    };
  }

  @NotNull
  private static String pointerTo(int index) {
    return "/ships/" + index;
  }

  private static void requireQuantumDrive(@NotNull QuantumDriveSupport support) {
    if (support == QuantumDriveSupport.NONE) {
      throw new BadRequestException("error.traderoute.ship.noQuantumDrive");
    }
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
  private static FlyingShip ship(
      @NotNull RouteShipEntry entry, @NotNull ShipType type, @Nullable QuantumDrive drive) {
    int capacity = capacityOf(type);
    if (capacity == 0) {
      throw new BadRequestException("error.traderoute.ship.noCargo");
    }
    if (entry.reservedScu() > capacity) {
      throw new BadRequestException("error.traderoute.ship.reserveAboveCapacity");
    }
    RouteShip ship =
        new RouteShip(
            type.getId(),
            entry.hangarShipId(),
            capacity,
            entry.reservedScu(),
            entry.startingCapital(),
            entry.quantumDriveId(),
            drive != null);
    return new FlyingShip(ship, drive, LandingPadSize.parse(type.getPadType()));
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
