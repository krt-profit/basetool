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

import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The answer to a measurement (REQ-MAP-001…006).
 *
 * @param sections the way between each two consecutive points, one less than the points
 * @param metres the whole distance in metres, or {@code null} as soon as one section has none
 * @param seconds the whole flight time in seconds, or {@code null} as soon as one section has none
 * @param distanceEstimated whether the distance of a section is an estimate
 * @param timeEstimated whether the time of a section or the drive's values are an estimate
 * @param drive the drive the time is computed with, or {@code null} without a ship or when nothing
 *     tells the ship's drive
 */
public record MeasurementResponse(
    @NotNull @Unmodifiable List<MeasuredSectionDto> sections,
    @Nullable Double metres,
    @Nullable Double seconds,
    boolean distanceEstimated,
    boolean timeEstimated,
    @Nullable MeasuredDriveDto drive) {

  /** Copies the list. */
  public MeasurementResponse {
    sections = List.copyOf(sections);
  }

  /**
   * Adds up the sections of a measurement.
   *
   * @param sections the sections in order
   * @param drive the drive the times are computed with, or {@code null} without a time
   * @return the answer
   */
  @NotNull
  static MeasurementResponse of(
      @NotNull List<MeasuredSectionDto> sections, @Nullable MeasuredDriveDto drive) {
    boolean anyEstimate = sections.stream().anyMatch(section -> !section.estimates().isEmpty());
    return new MeasurementResponse(
        sections,
        total(sections, MeasuredSectionDto::metres),
        total(sections, MeasuredSectionDto::seconds),
        sections.stream()
            .flatMap(section -> section.estimates().stream())
            .anyMatch(TravelEstimate::isOfDistance),
        drive != null && (anyEstimate || !drive.estimates().isEmpty()),
        drive);
  }

  @Nullable
  private static Double total(
      @NotNull List<MeasuredSectionDto> sections,
      @NotNull Function<MeasuredSectionDto, @Nullable Double> value) {
    List<Double> known = sections.stream().map(value).filter(Objects::nonNull).toList();
    return known.size() == sections.size()
        ? Double.valueOf(known.stream().mapToDouble(Double::doubleValue).sum())
        : null;
  }
}
