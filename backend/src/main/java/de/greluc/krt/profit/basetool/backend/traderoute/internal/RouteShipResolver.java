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
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
public class RouteShipResolver {

  private final ShipTypeRepository shipTypes;
  private final ShipRepository hangarShips;
  private final QuantumDriveCatalogue quantumDrives;
  private final ShipDrives shipDrives;
  private final RouteShipOutfits shipOutfits;

  /**
   * Resolves the ship list.
   *
   * @param entries the entries of a validated request
   * @param memberId the member who asks
   * @param standIns the entries whose type stands in for a hangar ship the member no longer has;
   *     one that left the pickers flies as long as its hold and its quantum drive are known
   * @return one ship per ship that flies, in the order of the entries
   * @throws TradeRouteProblemException when an id names nothing the member may use, a ship cannot
   *     fly a trade route or one keeps too much free
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true, noRollbackFor = TradeRouteProblemException.class)
  public List<FlyingShip> resolve(
      @NotNull List<RouteShipEntry> entries,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns) {
    return resolve(entries, memberId, standIns, Map.of());
  }

  /** Resolves a mission's ships with the grids selected for each entry on the server. */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true, noRollbackFor = TradeRouteProblemException.class)
  List<FlyingShip> resolve(
      @NotNull List<RouteShipEntry> entries,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns,
      @NotNull Map<Integer, ShipGrids> fleet) {
    return resolve(entries, memberId, standIns, fleet, true);
  }

  @NotNull
  private List<FlyingShip> resolve(
      @NotNull List<RouteShipEntry> entries,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns,
      @NotNull Map<Integer, ShipGrids> fleet,
      boolean planning) {
    Map<UUID, QuantumDriveSupport> supportByType = new HashMap<>();
    List<ShipType> types = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      ShipType type = typeOf(entries.get(index), index, memberId, standIns);
      if (entries.get(index).values() == null) {
        requireQuantumDrive(
            supportByType.computeIfAbsent(type.getId(), _ -> quantumDrives.supportOf(type)), index);
      }
      types.add(type);
    }
    Map<UUID, ShipOutfit> outfits = shipOutfits.read(entries, memberId);
    Map<Integer, ShipGrids> layout = new HashMap<>(fleet);
    Set<UUID> factory = new HashSet<>();
    for (int index = 0; planning && index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      if (entry.values() == null) {
        ShipOutfit outfit = entry.hangarShipId() == null ? null : outfits.get(entry.hangarShipId());
        layout.put(index, outfit == null ? ShipGrids.CATALOGUE : ShipGrids.of(outfit));
      }
      ShipGrids grids = layout.get(index);
      if (grids != null && grids.factory()) {
        factory.add(types.get(index).getId());
      }
    }
    Map<UUID, List<FreightGrid>> defaultGrids = shipOutfits.factoryGrids(factory);
    List<ShipDrive> drives = effectiveDrives(entries, types, outfits);
    List<FlyingShip> ships = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      ShipDrive.Known drive = knownDrive(drives.get(index), entry, index);
      if (drive == null
          && entry.values() == null
          && standIns.contains(index)
          && !OfferedShipTypes.isOffered(types.get(index))) {
        throw refused(
            TradeRouteProblemCode.TRADE_ROUTE_DRIVE_UNKNOWN,
            "error.traderoute.objective.unknownDrive",
            index);
      }
      UUID shipId = entry.hangarShipId();
      ShipOutfit outfit = shipId == null ? null : outfits.get(shipId);
      ShipType type = types.get(index);
      FlyingShip ship =
          ship(
              entry,
              index,
              type,
              drive,
              outfit,
              layout.get(index),
              defaultGrids.getOrDefault(type.getId(), List.of()));
      ships.addAll(Collections.nCopies(entry.ships(), ship));
    }
    return List.copyOf(ships);
  }

  /**
   * Tells what ships can do. A refusal leaves the caller's transaction usable.
   *
   * @param entries the entries of a stored request
   * @param memberId the member
   * @return one ship per ship that flies, in the order of the entries
   * @throws TradeRouteProblemException as for {@link #resolve}
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true, noRollbackFor = TradeRouteProblemException.class)
  public List<RouteJobShip> describe(
      @NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    return resolve(entries, memberId, Set.of(), Map.of(), false).stream()
        .map(FlyingShip::described)
        .toList();
  }

  /**
   * Finds the hangar ships a member has.
   *
   * @param entries the entries of a stored request
   * @param memberId the member
   * @return the hangar ships of the entries that are the member's own
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public Set<UUID> ownedShips(@NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    return entries.stream()
        .flatMap(entry -> Stream.ofNullable(entry.hangarShipId()))
        .filter(ship -> hangarShips.existsByIdAndOwnerId(ship, memberId))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Finds the hangar ships whose loadout leaves less room than the entry keeps free, or none.
   *
   * @param entries the entries of a stored request, whose hangar ships are the member's own
   * @param memberId the member
   * @return these hangar ships
   * @throws TradeRouteProblemException when a chosen loadout belongs to another ship of the member
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public Set<UUID> shipsWithoutRoom(@NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    Map<UUID, ShipOutfit> outfits = shipOutfits.read(entries, memberId);
    Set<UUID> ships = new HashSet<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      if (entry.hangarShipId() != null) {
        ShipType type = typeOfOwnShip(entry.hangarShipId(), pointerTo(index), memberId);
        ShipOutfit outfit = Objects.requireNonNull(outfits.get(entry.hangarShipId()));
        int scu = ShipHold.of(type, outfit.cargo()).scu();
        if (scu == 0 || scu < entry.reservedScu()) {
          ships.add(entry.hangarShipId());
        }
      }
    }
    return Set.copyOf(ships);
  }

  /** Finds the drives; without a chosen one a ship flies with its values' or its loadout's. */
  @NotNull
  private List<ShipDrive> effectiveDrives(
      @NotNull List<RouteShipEntry> entries,
      @NotNull List<ShipType> types,
      @NotNull Map<UUID, ShipOutfit> outfits) {
    List<ShipDrive> own = entries.stream().map(entry -> ownDrive(entry, outfits)).toList();
    List<ShipDriveQuery> queries = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      if (own.get(index) == null) {
        RouteShipEntry entry = entries.get(index);
        queries.add(
            new ShipDriveQuery(
                types.get(index).getId(), entry.hangarShipId(), entry.quantumDriveId()));
      }
    }
    Iterator<ShipDrive> answers = shipDrives.effectiveOf(queries).iterator();
    return own.stream().map(drive -> drive == null ? answers.next() : drive).toList();
  }

  /** Reads the drive a ship brings itself, or none when one is chosen or its type decides. */
  @Nullable
  private static ShipDrive ownDrive(
      @NotNull RouteShipEntry entry, @NotNull Map<UUID, ShipOutfit> outfits) {
    if (entry.quantumDriveId() != null) {
      return null;
    }
    if (entry.values() != null) {
      RouteShipDrive drive = entry.values().drive();
      return drive == null ? new ShipDrive.Unknown() : drive.known();
    }
    return entry.hangarShipId() == null
        ? null
        : Objects.requireNonNull(outfits.get(entry.hangarShipId())).drive();
  }

  @Nullable
  private static ShipDrive.Known knownDrive(
      @NotNull ShipDrive drive, @NotNull RouteShipEntry entry, int index) {
    return switch (drive) {
      case ShipDrive.Known known -> known;
      case ShipDrive.Unknown() -> null;
      case ShipDrive.Refused(DriveRefusal refusal) ->
          throw switch (refusal) {
            case NO_QUANTUM_DRIVE ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.quantumDrive",
                    pointerTo(index) + "/quantumDriveId",
                    Objects.requireNonNull(entry.quantumDriveId()));
            case NOT_OFFERED ->
                refused(
                    TradeRouteProblemCode.TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED,
                    "error.traderoute.ship.driveNotOffered",
                    index);
            case DOES_NOT_FIT ->
                refused(
                    TradeRouteProblemCode.TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING,
                    "error.traderoute.ship.driveDoesNotFit",
                    index);
          };
    };
  }

  @NotNull
  private static String pointerTo(int index) {
    return "/ships/" + index;
  }

  @NotNull
  private static TradeRouteProblemException refused(
      @NotNull TradeRouteProblemCode code, @NotNull String messageKey, int index) {
    return TradeRouteProblemException.ship(code, messageKey, index);
  }

  private static void requireQuantumDrive(@NotNull QuantumDriveSupport support, int index) {
    if (support == QuantumDriveSupport.NONE) {
      throw refused(
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE,
          "error.traderoute.ship.noQuantumDrive",
          index);
    }
  }

  @NotNull
  private ShipType typeOf(
      @NotNull RouteShipEntry entry,
      int index,
      @NotNull UUID memberId,
      @NotNull Set<Integer> standIns) {
    ShipType type =
        entry.hangarShipId() == null
            ? catalogueType(entry, index, standIns)
            : typeOfOwnShip(entry.hangarShipId(), pointerTo(index) + "/hangarShipId", memberId);
    if (type.getVehicleKind() != ShipVehicleKind.SPACESHIP) {
      throw refused(
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_SPACESHIP,
          "error.traderoute.ship.noSpaceship",
          index);
    }
    return type;
  }

  @NotNull
  private static FlyingShip ship(
      @NotNull RouteShipEntry entry,
      int index,
      @NotNull ShipType type,
      ShipDrive.@Nullable Known drive,
      @Nullable ShipOutfit outfit,
      @Nullable ShipGrids layout,
      @NotNull List<FreightGrid> grids) {
    ShipHold hold = holdOf(entry, type, outfit);
    NoHoldReason noRoom = hold.reasonOfNoRoom(outfit == null ? null : outfit.cargo());
    if (noRoom != null) {
      throw refused(noRoom.getProblemCode(), noRoom.getMessageKey(), index);
    }
    if (entry.reservedScu() > hold.scu()) {
      throw refused(
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY,
          "error.traderoute.ship.reserveAboveCapacity",
          index);
    }
    RouteShip ship =
        new RouteShip(
            type.getId(),
            hold.scu() - entry.reservedScu(),
            entry.startingCapital(),
            drive != null,
            hold.containerSizes(),
            packing(type, layout, hold, grids));
    return new FlyingShip(
        ship,
        entry.hangarShipId(),
        hold,
        drive,
        LandingPadSize.parse(type.getPadType()),
        outfit == null ? null : described(outfit, entry.quantumDriveId() != null));
  }

  @NotNull
  private static RoutePacking packing(
      @NotNull ShipType type,
      @Nullable ShipGrids layout,
      @NotNull ShipHold hold,
      @NotNull List<FreightGrid> factory) {
    Boolean dock = type.getIsLoadingDock();
    if (hold.certainty() != ShipHold.Certainty.KNOWN) {
      return new RoutePacking(RoutePacking.Hold.ESTIMATED, dock, null, List.of());
    }
    if (layout == null) {
      return new RoutePacking(RoutePacking.Hold.FROZEN, dock, null, List.of());
    }
    List<Integer> sizes = null;
    if (layout.asType() && type.getCargoContainerScu() != null) {
      sizes = wholeBoxes(type.getCargoContainerScu());
    }
    List<FreightGrid> freightGrids = layout.factory() ? factory : layout.installed();
    List<RoutePacking.Grid> grids =
        freightGrids.stream()
            .map(grid ->
                new RoutePacking.Grid((int) grid.capacityScu(), wholeBoxes(grid.containerScu())))
            .toList();
    return new RoutePacking(
        RoutePacking.Hold.CURRENT,
        dock,
        sizes,
        grids.stream().mapToInt(RoutePacking.Grid::capacityScu).sum() == hold.scu()
            ? grids
            : List.of());
  }

  @NotNull
  private static List<Integer> wholeBoxes(@NotNull List<Double> sizes) {
    return sizes.stream()
        .filter(size -> size >= 1 && size == Math.floor(size))
        .map(Double::intValue)
        .toList();
  }

  @NotNull
  private static ShipHold holdOf(
      @NotNull RouteShipEntry entry, @NotNull ShipType type, @Nullable ShipOutfit outfit) {
    if (entry.values() != null) {
      return ShipHold.of(entry.values());
    }
    return outfit == null ? ShipHold.ofType(type) : ShipHold.of(type, outfit.cargo());
  }

  @NotNull
  private static RouteJobLoadout described(@NotNull ShipOutfit outfit, boolean driveChosen) {
    return new RouteJobLoadout(
        outfit.loadoutId(), outfit.chosenGone(), RouteStandIns.of(outfit, driveChosen));
  }

  /** Finds the type; one with explicit values may have left the pickers since it was copied. */
  @NotNull
  private ShipType catalogueType(
      @NotNull RouteShipEntry entry, int index, @NotNull Set<Integer> standIns) {
    UUID shipTypeId = Objects.requireNonNull(entry.shipTypeId());
    ShipType type =
        shipTypes
            .findById(shipTypeId)
            .orElseThrow(() ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.shipType",
                    pointerTo(index) + "/shipTypeId",
                    shipTypeId));
    if (entry.values() == null && !standIns.contains(index) && !OfferedShipTypes.isOffered(type)) {
      throw refused(
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_NOT_OFFERED,
          "error.traderoute.ship.notOffered",
          index);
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
}
