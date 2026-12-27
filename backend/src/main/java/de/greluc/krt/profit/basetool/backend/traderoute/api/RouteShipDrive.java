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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.With;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The quantum drive a ship of a route flies with, with its own values, so that a copy of the route
 * keeps a crafted drive.
 *
 * @param itemId the drive's item, or {@code null} when the catalogue names none
 * @param source where the drive comes from
 * @param crafted whether crafting changed its speed
 * @param estimates why the values are an estimate, empty when they are the drive's own
 * @param values the values the flight times follow from
 * @param gameVersion the game version of the drive data, or {@code null} when nothing states it
 */
public record RouteShipDrive(
    @Nullable UUID itemId,
    @NotNull DriveSource source,
    boolean crafted,
    @With(AccessLevel.PRIVATE) @NotNull @Unmodifiable Set<@NotNull DriveEstimate> estimates,
    @NotNull QuantumDrive values,
    @Nullable @Size(max = RouteShipDrive.MAX_VERSION_LENGTH) String gameVersion) {

  /** The longest name of a game version. */
  static final int MAX_VERSION_LENGTH = 32;

  /** The slowest speed in m/s a flight time is computed with. */
  private static final double SLOWEST = 1e3;

  /** The highest speed in m/s and acceleration in m/s² a flight time is computed with. */
  private static final double HIGHEST = 1e12;

  /** The lowest acceleration in m/s² a flight time is computed with. */
  private static final double GENTLEST = 1;

  /** The longest spool-up and cooldown in seconds. */
  private static final double LONGEST = 3_600;

  /** Copies the set; a missing one is empty. */
  public RouteShipDrive {
    estimates = estimates == null ? Set.of() : Set.copyOf(estimates);
  }

  /**
   * Takes over a known drive.
   *
   * @param drive the drive
   * @return the same drive
   */
  public static RouteShipDrive of(ShipDrive.Known drive) {
    return new RouteShipDrive(
        drive.gameItemId(),
        drive.source(),
        drive.crafted(),
        drive.estimates(),
        drive.values(),
        drive.gameVersion());
  }

  /**
   * Hands the drive to the travel model.
   *
   * @return the same drive
   */
  public ShipDrive.Known known() {
    return new ShipDrive.Known(values, itemId, source, crafted, estimates, gameVersion);
  }

  /**
   * Whether two ships fly with the same drive and values, whatever game version stated them and
   * whatever makes the drive count.
   *
   * @param one a drive, or {@code null} for an unknown one
   * @param other another drive, or {@code null} for an unknown one
   * @return {@code false} when the drive or its values differ
   */
  public static boolean flySame(@Nullable RouteShipDrive one, @Nullable RouteShipDrive other) {
    if (one == null || other == null) {
      return one == null && other == null;
    }
    return Objects.equals(one.itemId, other.itemId) && one.values.equals(other.values);
  }

  /**
   * Leaves out what the reasons of an estimate say about a loadout.
   *
   * @return the same drive, still marked as an estimate
   */
  RouteShipDrive withoutLoadoutReasons() {
    return withEstimates(
        estimates.stream()
            .map(DriveEstimate::withoutLoadout)
            .collect(Collectors.toUnmodifiableSet()));
  }

  /**
   * Whether the drive tells what a ship's loadout holds (REQ-TRADE-104).
   *
   * @return {@code true} for the loadout's own drive and for a factory drive that stands in for it
   */
  @JsonIgnore
  @Schema(hidden = true)
  public boolean isOfLoadout() {
    return source == DriveSource.LOADOUT
        || estimates.contains(DriveEstimate.STALE_LOADOUT_ENTRY)
        || estimates.contains(DriveEstimate.EMPTY_LOADOUT_SLOT);
  }

  /**
   * Whether every flight time stays a finite number.
   *
   * @return {@code true} when all values lie within the bounds
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "The values of the quantum drive are out of bounds")
  public boolean isWithinBounds() {
    return values == null
        || (values.driveSpeed() >= SLOWEST
            && values.driveSpeed() <= HIGHEST
            && isAcceleration(values.stageOneAcceleration())
            && isAcceleration(values.stageTwoAcceleration())
            && values.spoolUpSeconds() <= LONGEST
            && values.cooldownSeconds() <= LONGEST);
  }

  private static boolean isAcceleration(double value) {
    return value >= GENTLEST && value <= HIGHEST;
  }
}
