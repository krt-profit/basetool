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

package de.greluc.krt.profit.basetool.backend.travel.internal.drive;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The quantum drives of the catalogue with a substitute for each size (REQ-TRADE-016). */
final class DriveTable {

  private final Map<UUID, QuantumDriveFacts> drives;

  /** The median of the complete drives by size. */
  private final Map<Integer, QuantumDrive> medians;

  /** The game version of the values, or {@code null} when nothing states it. */
  @Getter(AccessLevel.PACKAGE)
  @Accessors(fluent = true)
  private final @Nullable String gameVersion;

  /**
   * Indexes the drives. Only a selectable drive counts for a median.
   *
   * @param drives the drives of the catalogue
   * @param gameVersion the game version of their values, or {@code null} when nothing states it
   */
  DriveTable(@NotNull List<QuantumDriveFacts> drives, @Nullable String gameVersion) {
    this.gameVersion = gameVersion;
    this.drives =
        drives.stream()
            .collect(Collectors.toMap(QuantumDriveFacts::gameItemId, Function.identity()));
    Map<Integer, List<QuantumDrive>> complete =
        drives.stream()
            .filter(drive -> drive.selectable() && drive.size() != null)
            .collect(
                Collectors.groupingBy(
                    drive -> Objects.requireNonNull(drive.size()),
                    Collectors.flatMapping(
                        drive -> Stream.ofNullable(valuesOf(drive, drive.driveSpeed())),
                        Collectors.toList())));
    this.medians = new HashMap<>();
    complete.forEach((size, values) -> {
      if (!values.isEmpty()) {
        medians.put(size, medianOf(values));
      }
    });
  }

  /**
   * Finds a drive.
   *
   * @param gameItemId the item, or {@code null}
   * @return the drive, or {@code null} when the catalogue has no such drive
   */
  @Nullable
  QuantumDriveFacts find(@Nullable UUID gameItemId) {
    return gameItemId == null ? null : drives.get(gameItemId);
  }

  /**
   * Returns the substitute for a drive whose values the model cannot use: each value is the median
   * of that value over the complete drives of the size.
   *
   * @param size the size, or {@code null} when unknown
   * @return the substitute, or {@code null} without a complete drive of the size
   */
  @Nullable
  QuantumDrive medianOfSize(@Nullable Integer size) {
    return size == null ? null : medians.get(size);
  }

  /**
   * Reads the values the travel-time model needs.
   *
   * @param drive the drive
   * @param driveSpeed the speed it cruises at in m/s, which crafting may have changed, or {@code
   *     null}
   * @return the values, or {@code null} when one is missing or they are implausible
   */
  @Nullable
  static QuantumDrive valuesOf(@NotNull QuantumDriveFacts drive, @Nullable Double driveSpeed) {
    Double engageSpeed = drive.engageSpeed();
    Double stageOne = drive.stageOneAcceleration();
    Double stageTwo = drive.stageTwoAcceleration();
    Double spoolUp = drive.spoolUpSeconds();
    Double cooldown = drive.cooldownSeconds();
    if (driveSpeed == null
        || engageSpeed == null
        || stageOne == null
        || stageTwo == null
        || spoolUp == null
        || cooldown == null
        || !QuantumDrive.isPlausible(
            driveSpeed, engageSpeed, stageOne, stageTwo, spoolUp, cooldown)) {
      return null;
    }
    return new QuantumDrive(driveSpeed, engageSpeed, stageOne, stageTwo, spoolUp, cooldown);
  }

  /**
   * Takes the median of each value. The medians keep the engage speed below the drive speed, since
   * that holds in every drive.
   */
  @NotNull
  private static QuantumDrive medianOf(@NotNull List<QuantumDrive> drives) {
    return new QuantumDrive(
        median(drives, QuantumDrive::driveSpeed),
        median(drives, QuantumDrive::engageSpeed),
        median(drives, QuantumDrive::stageOneAcceleration),
        median(drives, QuantumDrive::stageTwoAcceleration),
        median(drives, QuantumDrive::spoolUpSeconds),
        median(drives, QuantumDrive::cooldownSeconds));
  }

  private static double median(
      @NotNull List<QuantumDrive> drives, @NotNull ToDoubleFunction<QuantumDrive> value) {
    double[] sorted = drives.stream().mapToDouble(value).sorted().toArray();
    int middle = sorted.length / 2;
    return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
  }
}
