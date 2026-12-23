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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.starmap.internal.ShownObjects;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapProperties;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Measures the way over a chain of points on the geometry kept ready (REQ-MAP-001…007). It changes
 * no data.
 */
@Service
@RequiredArgsConstructor
public class MeasurementService {

  private static final MeasuringShips.Resolved NO_SHIP = new MeasuringShips.Resolved(null, null);

  private final ShownObjects shownObjects;
  private final TravelGeometrySource geometries;
  private final MeasuringShips ships;
  private final StarmapProperties properties;
  private final MeasurementMetrics metrics;

  /**
   * Measures. A refused request is no measurement and is not counted.
   *
   * @param request the validated request
   * @return the sections and the total
   * @throws BadRequestException when a point cannot be measured, there are too many of them, or the
   *     ship cannot be used
   */
  @NotNull
  public MeasurementResponse measure(@NotNull MeasurementRequest request) {
    long start = System.nanoTime();
    try {
      MeasurementResponse answer = compute(request);
      metrics.record(
          MeasurementOutcome.of(answer, request.ship() != null), System.nanoTime() - start);
      return answer;
    } catch (AppException refused) {
      throw refused;
    } catch (RuntimeException failure) {
      metrics.record(MeasurementOutcome.FAILED, System.nanoTime() - start);
      throw failure;
    }
  }

  @NotNull
  private MeasurementResponse compute(@NotNull MeasurementRequest request) {
    List<UUID> points = request.points();
    if (points.size() > properties.measure().maxPoints()) {
      throw new BadRequestException("error.starmap.measure.points.tooMany");
    }
    TravelGeometry geometry = geometries.current();
    MeasuringShips.Resolved ship = request.ship() == null ? NO_SHIP : ships.resolve(request.ship());
    TravelConditions conditions =
        new TravelConditions(
            ship.drives(),
            request.avoided() == null
                ? Avoidances.NONE
                : request.avoided().in(geometry.systemGraph()),
            ship.size());
    List<TravelLeg> legs = new ArrayList<>();
    for (int index = 1; index < points.size(); index++) {
      legs.add(
          geometry.leg(
              new TravelPlace.MapObject(points.get(index - 1)),
              new TravelPlace.MapObject(points.get(index)),
              conditions));
    }
    Set<UUID> shown = shownObjects.among(named(points, legs));
    points.forEach(
        point -> requireMeasurable(shown.contains(point) ? geometry.kindOf(point) : null));
    List<MeasuredSectionDto> sections =
        legs.stream().map(leg -> MeasuredSectionDto.of(leg, shown)).toList();
    return MeasurementResponse.of(
        sections, ship.drive() == null ? null : MeasuredDriveDto.of(ship.drive()));
  }

  /** Collects every object the answer could name; a kept geometry may still hold a hidden one. */
  @NotNull
  private static Set<UUID> named(@NotNull List<UUID> points, @NotNull List<TravelLeg> legs) {
    Set<UUID> named = new HashSet<>(points);
    for (TravelLeg leg : legs) {
      if (leg instanceof TravelLeg.Known known) {
        for (PathPoint point : known.path()) {
          if (point instanceof PathPoint.MapObject(UUID objectId)) {
            named.add(objectId);
          }
        }
      }
    }
    return named;
  }

  /**
   * A star system is no point, and a body has none until its radius is known (REQ-MAP-003).
   *
   * @param kind what the point is, or {@code null} for one that is unknown or that the map does not
   *     show
   */
  private static void requireMeasurable(@Nullable TravelObjectKind kind) {
    switch (kind) {
      case null -> throw new BadRequestException("error.starmap.measure.points.unknown");
      case STAR_SYSTEM -> throw new BadRequestException("error.starmap.measure.points.starSystem");
      case STAR, PLANET, MOON ->
          throw new BadRequestException("error.starmap.measure.points.celestialBody");
      case GROUND_PLACE, STATION, OTHER -> {}
    }
  }
}
