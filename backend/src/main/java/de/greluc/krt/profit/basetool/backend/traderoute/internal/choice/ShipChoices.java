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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteStandIns;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipHold;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.OwnShipChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.RouteLoadoutSummary;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipLoadoutChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipOutfitChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipTypeChoice;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Lists the ships a member can plan a route with (REQ-TRADE-017, REQ-TRADE-018). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ShipChoices {

  /** Orders own ships by their name, one without a name by its type. */
  private static final Comparator<OwnShipChoice> OWN_BY_NAME =
      Comparator.<OwnShipChoice, String>comparing(
              ship -> ship.name() == null ? ship.typeName() : ship.name(),
              String.CASE_INSENSITIVE_ORDER)
          .thenComparing(OwnShipChoice::id);

  private static final Comparator<ShipTypeChoice> TYPES_BY_NAME =
      Comparator.comparing(ShipTypeChoice::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(ShipTypeChoice::id);

  private final ShipTypeRepository shipTypes;
  private final QuantumDriveCatalogue quantumDrives;
  private final ShipDrives shipDrives;
  private final MemberShips memberShips;
  private final HangarOutfits outfits;
  private final StoredLoadouts storedLoadouts;

  /**
   * Lists the ships with the active and factory outfits and optionally their stored alternatives.
   *
   * @param memberId the member who asks
   * @param summary whether to defer stored loadouts while preserving the picker decision
   * @return their hangar ships, those without room for cargo included, and the types on offer
   */
  @NotNull
  public ShipChoicesResponse list(@NotNull UUID memberId, boolean summary) {
    Map<UUID, ShipType> flying =
        shipTypes.findAllById(quantumDrives.capableShipTypes()).stream()
            .filter(type -> type.getVehicleKind() == ShipVehicleKind.SPACESHIP)
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    List<MemberShip> own =
        memberShips.shipsOf(memberId).stream()
            .filter(ship -> flying.containsKey(ship.shipTypeId()))
            .toList();
    if (own.isEmpty()) {
      return new ShipChoicesResponse(List.of(), types(flying.values()));
    }
    Map<UUID, ShipType> byShip =
        own.stream()
            .collect(
                Collectors.toMap(
                    MemberShip::id, ship -> Objects.requireNonNull(flying.get(ship.shipTypeId()))));
    List<StoredLoadout> stored = storedLoadouts.ofShips(byShip.keySet(), memberId);
    Map<UUID, Map<LoadoutChoice, ShipOutfit>> flownWith =
        outfits.read(byShip.keySet(), summary ? List.of() : stored);
    Map<UUID, List<StoredLoadout>> loadouts =
        stored.stream().collect(Collectors.groupingBy(StoredLoadout::shipId));
    Set<UUID> withRoom =
        summary
            ? outfits.withRoom(
                flownWith,
                loadouts,
                (id, cargo) -> ShipHold.of(Objects.requireNonNull(byShip.get(id)), cargo).scu() > 0)
            : Set.of();
    return new ShipChoicesResponse(
        own.stream()
            .filter(ship -> flownWith.containsKey(ship.id()))
            .map(ship ->
                own(
                    ship,
                    Objects.requireNonNull(byShip.get(ship.id())),
                    Objects.requireNonNull(flownWith.get(ship.id())),
                    loadouts.getOrDefault(ship.id(), List.of()),
                    summary && loadouts.containsKey(ship.id())
                        ? new RouteLoadoutSummary(withRoom.contains(ship.id()))
                        : null))
            .sorted(OWN_BY_NAME)
            .toList(),
        types(flying.values()));
  }

  /**
   * Reads all loadouts of one ship the member can pick.
   *
   * @param memberId the caller
   * @param shipId the selected hangar ship
   * @return the complete ship choice
   * @throws NotFoundException if the member cannot pick this ship
   */
  @NotNull
  public OwnShipChoice detail(@NotNull UUID memberId, @NotNull UUID shipId) {
    MemberShip ship = memberShips.findShown(shipId, memberId).orElseThrow(ShipChoices::absent);
    ShipType type =
        shipTypes
            .findById(ship.shipTypeId())
            .filter(candidate -> candidate.getVehicleKind() == ShipVehicleKind.SPACESHIP)
            .filter(candidate -> quantumDrives.supportOf(candidate) != QuantumDriveSupport.NONE)
            .orElseThrow(ShipChoices::absent);
    Set<UUID> selected = Set.of(shipId);
    List<StoredLoadout> stored = storedLoadouts.ofShips(selected, memberId);
    Map<LoadoutChoice, ShipOutfit> flown = outfits.read(selected, stored).get(shipId);
    if (flown == null) {
      throw absent();
    }
    return own(ship, type, flown, stored, null);
  }

  @NotNull
  private static NotFoundException absent() {
    return new NotFoundException("Hangar ship not found");
  }

  @NotNull
  private static OwnShipChoice own(
      @NotNull MemberShip ship,
      @NotNull ShipType type,
      @NotNull Map<LoadoutChoice, ShipOutfit> outfits,
      @NotNull List<StoredLoadout> loadouts,
      @Nullable RouteLoadoutSummary summary) {
    Function<LoadoutChoice, ShipOutfitChoice> with =
        choice -> outfit(type, Objects.requireNonNull(outfits.get(choice)));
    return new OwnShipChoice(
        ship.id(),
        type.getId(),
        ship.name(),
        type.getName(),
        type.getNameDe(),
        with.apply(new LoadoutChoice.Active()),
        with.apply(new LoadoutChoice.Default()),
        summary != null
            ? List.of()
            : loadouts.stream()
                .map(loadout ->
                    new ShipLoadoutChoice(
                        loadout.id(),
                        loadout.name(),
                        with.apply(new LoadoutChoice.Stored(loadout.id()))))
                .toList(),
        summary);
  }

  @NotNull
  private static ShipOutfitChoice outfit(@NotNull ShipType type, @NotNull ShipOutfit outfit) {
    ShipHold hold = ShipHold.of(type, outfit.cargo());
    return new ShipOutfitChoice(
        hold.scu(),
        hold.certainty() == ShipHold.Certainty.ESTIMATED || RouteStandIns.touchHold(outfit),
        hold.reasonOfNoRoom(outfit.cargo()),
        knowledgeOf(outfit.drive()));
  }

  @NotNull
  private List<ShipTypeChoice> types(@NotNull Collection<ShipType> flying) {
    List<ShipType> offered =
        flying.stream()
            .filter(OfferedShipTypes::isOffered)
            .filter(type -> ShipHold.ofType(type).scu() > 0)
            .toList();
    List<ShipDrive> drives =
        shipDrives.effectiveOf(
            offered.stream().map(type -> new ShipDriveQuery(type.getId(), null, null)).toList());
    return IntStream.range(0, offered.size())
        .mapToObj(index -> type(offered.get(index), drives.get(index)))
        .sorted(TYPES_BY_NAME)
        .toList();
  }

  @NotNull
  private static ShipTypeChoice type(@NotNull ShipType type, @NotNull ShipDrive drive) {
    return new ShipTypeChoice(
        type.getId(),
        type.getName(),
        type.getNameDe(),
        ShipHold.ofType(type).scu(),
        knowledgeOf(drive));
  }

  /** Without a chosen drive none is refused. */
  @NotNull
  private static DriveKnowledge knowledgeOf(@NotNull ShipDrive drive) {
    return switch (drive) {
      case ShipDrive.Known known when known.estimates().isEmpty() -> DriveKnowledge.KNOWN;
      case ShipDrive.Known _ -> DriveKnowledge.ESTIMATED;
      case ShipDrive.Unknown _, ShipDrive.Refused _ -> DriveKnowledge.UNKNOWN;
    };
  }
}
