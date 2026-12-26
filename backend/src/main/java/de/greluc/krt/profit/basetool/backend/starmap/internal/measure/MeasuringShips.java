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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementRequest.MeasuringShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Finds the ship a measurement is timed for (REQ-MAP-004). */
@Component
@RequiredArgsConstructor
class MeasuringShips {

  private final ShipTypeRepository shipTypes;
  private final QuantumDriveCatalogue quantumDrives;
  private final ShipDrives shipDrives;
  private final MemberShips memberShips;
  private final AuthHelperService authHelper;

  /**
   * Resolves the ship of a request. Cargo space does not matter.
   *
   * @param ship the ship type and the drive the member chose
   * @return the ship
   * @throws BadRequestException when the type is not offered, the ship is not the member's, or it
   *     has no quantum drive or does not take the chosen one
   */
  @NotNull
  @Transactional(readOnly = true)
  public Resolved resolve(@NotNull MeasuringShip ship) {
    ShipType type =
        ship.hangarShipId() == null ? offeredType(ship) : typeOfOwnShip(ship.hangarShipId());
    if (quantumDrives.supportOf(type) == QuantumDriveSupport.NONE) {
      throw new BadRequestException("error.starmap.measure.ship.noQuantumDrive");
    }
    ShipDrive drive =
        shipDrives
            .effectiveOf(
                List.of(
                    new ShipDriveQuery(type.getId(), ship.hangarShipId(), ship.quantumDriveId())))
            .getFirst();
    return new Resolved(usable(drive), LandingPadSize.parse(type.getPadType()));
  }

  @NotNull
  private ShipType offeredType(@NotNull MeasuringShip ship) {
    return Optional.ofNullable(ship.shipTypeId())
        .flatMap(shipTypes::findById)
        .filter(OfferedShipTypes::isOffered)
        .orElseThrow(() -> new BadRequestException("error.starmap.measure.ship.notOffered"));
  }

  /** Another member's ship is refused like one there is not. */
  @NotNull
  private ShipType typeOfOwnShip(@NotNull UUID hangarShipId) {
    return authHelper
        .currentUserId()
        .flatMap(member -> memberShips.find(hangarShipId, member))
        .flatMap(ship -> shipTypes.findById(ship.shipTypeId()))
        .orElseThrow(() -> new BadRequestException("error.starmap.measure.ship.unknown"));
  }

  @Nullable
  private static ShipDrive.Known usable(@NotNull ShipDrive drive) {
    return switch (drive) {
      case ShipDrive.Known known -> known;
      case ShipDrive.Unknown() -> null;
      case ShipDrive.Refused(var refusal) ->
          throw new BadRequestException(
              switch (refusal) {
                case NO_QUANTUM_DRIVE -> "error.starmap.measure.drive.unknown";
                case NOT_OFFERED -> "error.starmap.measure.drive.notOffered";
                case DOES_NOT_FIT -> "error.starmap.measure.drive.doesNotFit";
              });
    };
  }

  /**
   * The ship of a measurement.
   *
   * @param drive the drive it flies with, or {@code null} when nothing tells it
   * @param size its landing pad size, or {@code null} when unknown
   */
  record Resolved(@Nullable ShipDrive.Known drive, @Nullable LandingPadSize size) {

    /**
     * Returns what a time is computed with.
     *
     * @return the drive's values, none while the drive is unknown
     */
    @NotNull
    @Unmodifiable
    List<QuantumDrive> drives() {
      return drive == null ? List.of() : List.of(drive.values());
    }
  }
}
