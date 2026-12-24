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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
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

  /** The slots whose part changes the drive or the hold. */
  private static final Set<LoadoutSlotKind> ROUTE_SLOTS =
      Set.of(LoadoutSlotKind.QUANTUM_DRIVE, LoadoutSlotKind.MODULE);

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
      if (entries.get(index).values() == null) {
        requireQuantumDrive(
            supportByType.computeIfAbsent(type.getId(), _ -> quantumDrives.supportOf(type)));
      }
      types.add(type);
    }
    Map<UUID, ShipOutfit> outfits = shipOutfits.read(entries, memberId);
    List<ShipDrive> drives = effectiveDrives(entries, types, outfits);
    List<FlyingShip> ships = new ArrayList<>();
    for (int index = 0; index < entries.size(); index++) {
      RouteShipEntry entry = entries.get(index);
      ShipDrive.Known drive = knownDrive(drives.get(index), entry, pointerTo(index));
      UUID shipId = entry.hangarShipId();
      ShipOutfit outfit = shipId == null ? null : outfits.get(shipId);
      FlyingShip ship = ship(entry, types.get(index), drive, outfit);
      ships.addAll(Collections.nCopies(entry.ships(), ship));
    }
    return List.copyOf(ships);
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
      @NotNull ShipDrive drive, @NotNull RouteShipEntry entry, @NotNull String pointer) {
    return switch (drive) {
      case ShipDrive.Known known -> known;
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
            ? catalogueType(entry, pointer + "/shipTypeId")
            : typeOfOwnShip(entry.hangarShipId(), pointer + "/hangarShipId", memberId);
    requireSpaceship(type);
    return type;
  }

  @NotNull
  private static FlyingShip ship(
      @NotNull RouteShipEntry entry,
      @NotNull ShipType type,
      ShipDrive.@Nullable Known drive,
      @Nullable ShipOutfit outfit) {
    ShipHold hold = holdOf(entry, type, outfit);
    if (hold.scu() == 0) {
      throw new BadRequestException(reasonOfNoHold(hold, outfit));
    }
    if (entry.reservedScu() > hold.scu()) {
      throw new BadRequestException("error.traderoute.ship.reserveAboveCapacity");
    }
    RouteShip ship =
        new RouteShip(
            type.getId(),
            hold.scu() - entry.reservedScu(),
            entry.startingCapital(),
            drive != null,
            hold.containerSizes());
    return new FlyingShip(
        ship,
        entry.hangarShipId(),
        hold,
        drive,
        LandingPadSize.parse(type.getPadType()),
        outfit == null ? null : described(outfit, entry.quantumDriveId() != null));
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
  private static String reasonOfNoHold(@NotNull ShipHold hold, @Nullable ShipOutfit outfit) {
    if (hold.certainty() == ShipHold.Certainty.UNKNOWN) {
      return "error.traderoute.ship.cargoUnknown";
    }
    return outfit != null && outfit.cargo() instanceof OutfitCargo.Amount
        ? "error.traderoute.ship.noCargoInLoadout"
        : "error.traderoute.ship.noCargo";
  }

  @NotNull
  private static RouteJobLoadout described(@NotNull ShipOutfit outfit, boolean driveChosen) {
    return new RouteJobLoadout(
        outfit.loadoutId(),
        outfit.chosenGone(),
        outfit.standIns().stream().filter(part -> matters(part.kind(), driveChosen)).toList());
  }

  /** Whether a slot changes the route; one that is no equipment any more may have held cargo. */
  private static boolean matters(@Nullable LoadoutSlotKind kind, boolean driveChosen) {
    return kind == null
        || (ROUTE_SLOTS.contains(kind) && !(driveChosen && kind == LoadoutSlotKind.QUANTUM_DRIVE));
  }

  /** Finds the type; one with explicit values may have left the pickers since it was copied. */
  @NotNull
  private ShipType catalogueType(@NotNull RouteShipEntry entry, @NotNull String pointer) {
    UUID shipTypeId = Objects.requireNonNull(entry.shipTypeId());
    ShipType type =
        shipTypes
            .findById(shipTypeId)
            .orElseThrow(() ->
                TradeRouteProblemException.unknownReference(
                    "error.traderoute.unknown.shipType", pointer, shipTypeId));
    if (entry.values() == null && !OfferedShipTypes.isOffered(type)) {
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
}
