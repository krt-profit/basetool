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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * The way between two ends.
 *
 * @param points its points in flying order
 * @param sections the way between each two points
 * @param estimates why it is an estimate
 */
record LegPath(
    @NotNull List<PathPoint> points,
    @NotNull List<PathSection> sections,
    @NotNull Set<TravelEstimate> estimates) {

  /**
   * Builds the way of a single section.
   *
   * @param from where it starts
   * @param to where it leads
   * @param section the section
   * @param estimates why it is an estimate
   * @return the way
   */
  @NotNull
  static LegPath direct(
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull PathSection section,
      @NotNull Set<TravelEstimate> estimates) {
    return new LegPath(List.of(from.point(), to.point()), List.of(section), estimates);
  }

  /**
   * Builds the way that stays at a place.
   *
   * @param point the place
   * @return the way without a section
   */
  @NotNull
  static LegPath at(@NotNull PathPoint point) {
    return new LegPath(List.of(point), List.of(), Set.of());
  }

  /**
   * Lets the way of jumps start and end at the surfaces of its ends instead of their centres.
   *
   * @param startRadius how far from the start's position it begins, in metres
   * @param endRadius how far from the destination's position it stops, in metres
   * @return the shorter way
   */
  @NotNull
  LegPath betweenSurfaces(double startRadius, double endRadius) {
    if (startRadius == 0 && endRadius == 0) {
      return this;
    }
    List<PathSection> shortened = new ArrayList<>(sections);
    shorten(shortened, 0, startRadius);
    shorten(shortened, shortened.size() - 1, endRadius);
    return new LegPath(points, shortened, estimates);
  }

  private static void shorten(@NotNull List<PathSection> jumps, int index, double metres) {
    jumps.set(index, new PathSection.Jump(Math.max(0, jumps.get(index).metres() - metres)));
  }

  /**
   * Adds up the sections.
   *
   * @return the distance in metres
   */
  double metres() {
    return sections.stream().mapToDouble(PathSection::metres).sum();
  }

  /**
   * Continues the way with another one.
   *
   * @param next the way that starts where this one ends
   * @return both ways in one
   */
  @NotNull
  LegPath then(@NotNull LegPath next) {
    Set<TravelEstimate> all = new HashSet<>(estimates);
    all.addAll(next.estimates);
    return new LegPath(
        joined(points, next.points.subList(1, next.points.size())),
        joined(sections, next.sections),
        all);
  }

  @NotNull
  private static <T> List<T> joined(@NotNull List<T> first, @NotNull List<T> second) {
    return Stream.concat(first.stream(), second.stream()).toList();
  }

  /**
   * Builds the way of the jumps over some waypoints.
   *
   * @param from the point it starts at
   * @param start the start's position
   * @param over the waypoints in flying order
   * @param to the point it leads to
   * @param destination the destination's position
   * @param estimates why the way is an estimate
   * @return the way
   */
  @NotNull
  static LegPath over(
      @NotNull PathPoint from,
      @NotNull StarmapPosition start,
      @NotNull List<Waypoint> over,
      @NotNull PathPoint to,
      @NotNull StarmapPosition destination,
      @NotNull Set<TravelEstimate> estimates) {
    List<PathPoint> points = new ArrayList<>();
    List<PathSection> sections = new ArrayList<>();
    points.add(from);
    StarmapPosition here = start;
    for (Waypoint waypoint : over) {
      points.add(new PathPoint.MapObject(waypoint.objectId()));
      sections.add(new PathSection.Jump(here.distanceTo(waypoint.position())));
      here = waypoint.position();
    }
    points.add(to);
    sections.add(new PathSection.Jump(here.distanceTo(destination)));
    return new LegPath(points, sections, estimates);
  }
}
