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

import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The way between two consecutive measuring points (REQ-MAP-002, REQ-MAP-006).
 *
 * @param status whether the way is known
 * @param metres the flown distance in metres, or {@code null} without a known way
 * @param straightMetres the straight line in metres where the flown path differs from it within one
 *     star system, else {@code null}
 * @param seconds the flight time in seconds, or {@code null} when none is known
 * @param untimed why the section never has a flight time, or {@code null}
 * @param estimates why the values are an estimate, empty when they are none
 * @param path the points of the way in flying order, empty without a known way
 * @param steps the way between each two points of the path
 * @param detour how the way differs from the one without a closed tunnel, or {@code null}
 * @param gap what is missing for the distance, or {@code null}
 * @param closures why the way cannot be flown, empty when it can
 */
public record MeasuredSectionDto(
    @NotNull MeasuredSectionStatus status,
    @Nullable Double metres,
    @Nullable Double straightMetres,
    @Nullable Double seconds,
    @Nullable UntimedReason untimed,
    @NotNull @Unmodifiable Set<TravelEstimate> estimates,
    @NotNull @Unmodifiable List<MeasuredPathPointDto> path,
    @NotNull @Unmodifiable List<MeasuredStepDto> steps,
    @Nullable MeasuredDetourDto detour,
    @Nullable TravelGap gap,
    @NotNull @Unmodifiable Set<ClosureReason> closures) {

  /** Copies the collections. */
  public MeasuredSectionDto {
    estimates = Set.copyOf(estimates);
    path = List.copyOf(path);
    steps = List.copyOf(steps);
    closures = Set.copyOf(closures);
  }

  /**
   * Takes a leg of the travel model.
   *
   * @param leg the leg
   * @param untimed why it has no flight time whatever the ship, or {@code null}
   * @param shown the objects the map shows, the only ones a path may name
   * @return the section
   */
  @NotNull
  static MeasuredSectionDto of(
      @NotNull TravelLeg leg, @Nullable UntimedReason untimed, @NotNull Set<UUID> shown) {
    return switch (leg) {
      case TravelLeg.Known known when isUntold(known) ->
          withoutWay(MeasuredSectionStatus.UNKNOWN, TravelGap.NO_DISTANCE, Set.of());
      case TravelLeg.Known known ->
          new MeasuredSectionDto(
              MeasuredSectionStatus.KNOWN,
              known.metres(),
              isStraight(known.sections()) ? null : known.straightMetres(),
              untimed == null ? known.seconds() : null,
              untimed,
              known.estimates(),
              known.path().stream().map(point -> MeasuredPathPointDto.of(point, shown)).toList(),
              known.sections().stream().map(MeasuredStepDto::of).toList(),
              MeasuredDetourDto.of(known.detour(), untimed == null),
              null,
              Set.of());
      case TravelLeg.Unknown unknown ->
          withoutWay(MeasuredSectionStatus.UNKNOWN, unknown.gap(), Set.of());
      case TravelLeg.Unreachable unreachable ->
          withoutWay(MeasuredSectionStatus.UNREACHABLE, null, unreachable.reasons());
    };
  }

  /**
   * Whether a leg has no length only because one position or orbit stands in for both ends
   * (REQ-MAP-003).
   */
  private static boolean isUntold(@NotNull TravelLeg.Known leg) {
    return leg.metres() == 0 && leg.estimates().stream().anyMatch(TravelEstimate::isOfDistance);
  }

  /** Whether a path is one jump at most, so that it is the straight line itself. */
  private static boolean isStraight(@NotNull List<PathSection> sections) {
    return sections.isEmpty()
        || (sections.size() == 1 && sections.getFirst() instanceof PathSection.Jump);
  }

  @NotNull
  private static MeasuredSectionDto withoutWay(
      @NotNull MeasuredSectionStatus status,
      @Nullable TravelGap gap,
      @NotNull Set<ClosureReason> closures) {
    return new MeasuredSectionDto(
        status, null, null, null, null, Set.of(), List.of(), List.of(), null, gap, closures);
  }
}
