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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringDrivesDto.OfferedDrive;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringShipsDto.OfferedType;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringShipsDto.OwnShip;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveChoices;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists the ships and drives a member can measure with (REQ-MAP-004). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeasuringShipChoices {

  /** Orders own ships by their name, one without a name by its type. */
  private static final Comparator<OwnShip> OWN_BY_NAME =
      Comparator.<OwnShip, String>comparing(
              ship -> ship.name() == null ? ship.typeName() : ship.name(),
              String.CASE_INSENSITIVE_ORDER)
          .thenComparing(OwnShip::id);

  /** Orders drives by size, then by name; one without a size stands last. */
  private static final Comparator<OfferedDrive> BY_SIZE =
      Comparator.comparing(OfferedDrive::size, Comparator.nullsLast(Comparator.naturalOrder()))
          .thenComparing(OfferedDrive::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(OfferedDrive::id);

  private final ShipTypeRepository shipTypes;
  private final GameItemRepository gameItems;
  private final QuantumDriveCatalogue quantumDrives;
  private final ShipDrives shipDrives;
  private final MemberShips memberShips;
  private final AuthHelperService authHelper;

  /**
   * Lists the ships the signed-in member can choose. Cargo space does not matter.
   *
   * @return their own ships and the offered ship types, each with a quantum drive
   */
  @NotNull
  public MeasuringShipsDto ships() {
    Map<UUID, ShipType> capable =
        shipTypes.findAllById(quantumDrives.capableShipTypes()).stream()
            .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    List<OwnShip> own =
        authHelper.currentUserId().map(memberShips::shipsOf).orElse(List.of()).stream()
            .flatMap(ship -> Stream.ofNullable(ownShip(ship, capable.get(ship.shipTypeId()))))
            .sorted(OWN_BY_NAME)
            .toList();
    List<OfferedType> types =
        capable.values().stream()
            .filter(OfferedShipTypes::isOffered)
            .map(type -> new OfferedType(type.getId(), type.getName(), type.getNameDe()))
            .sorted(
                Comparator.comparing(OfferedType::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(OfferedType::id))
            .toList();
    return new MeasuringShipsDto(own, types);
  }

  /**
   * Lists the drives a member can choose for a ship type.
   *
   * @param shipTypeId the ship type
   * @return the drives, none for a type that takes none
   */
  @NotNull
  public MeasuringDrivesDto drives(@NotNull UUID shipTypeId) {
    DriveChoices choices = shipDrives.choicesFor(shipTypeId);
    return new MeasuringDrivesDto(
        choices.fitKnown(),
        gameItems.findAllById(choices.driveIds()).stream()
            .map(item -> drive(item, choices.factoryDriveId()))
            .sorted(BY_SIZE)
            .toList());
  }

  @Nullable
  private static OwnShip ownShip(@NotNull MemberShip ship, @Nullable ShipType type) {
    return type == null
        ? null
        : new OwnShip(ship.id(), type.getId(), ship.name(), type.getName(), type.getNameDe());
  }

  @NotNull
  private static OfferedDrive drive(@NotNull GameItem item, @Nullable UUID factoryDriveId) {
    return new OfferedDrive(
        item.getId(),
        item.getName(),
        item.getNameDe(),
        item.getSizeClass(),
        Objects.equals(item.getId(), factoryDriveId));
  }
}
