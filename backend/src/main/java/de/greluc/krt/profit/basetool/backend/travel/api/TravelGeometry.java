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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One state of the starmap's geometry (REQ-TRADE-043). It never changes, so everything computed on
 * one instance rests on the same data; it is safe to share between threads.
 */
public interface TravelGeometry {

  /**
   * Names the data and the settings this geometry computes with.
   *
   * @return a digest that is equal exactly for equal data and settings, on every replica
   */
  @NotNull
  String version();

  /**
   * Returns the jump tunnels between the systems.
   *
   * @return the system graph
   */
  @NotNull
  SystemGraph systemGraph();

  /**
   * Tells what an object of the starmap is.
   *
   * @param starmapObjectId the object
   * @return its kind, or {@code null} for an object this geometry does not know
   */
  @Nullable
  TravelObjectKind kindOf(@NotNull UUID starmapObjectId);

  /**
   * Finds the body a place stands on (REQ-MAP-003).
   *
   * @param starmapObjectId the place
   * @return the planet or moon, or {@code null} for an object that stands on none
   */
  @Nullable
  UUID groundOf(@NotNull UUID starmapObjectId);

  /**
   * Finds the body whose centre lies nearest to a place, by the place's own position.
   *
   * @param starmapObjectId the place
   * @param within how far the centre may lie from it, in metres
   * @return the planet or moon, or {@code null} when none is that near, the object has no position
   *     or is a celestial body itself
   */
  @Nullable
  UUID bodyNear(@NotNull UUID starmapObjectId, double within);

  /**
   * Computes the way between two places (REQ-TRADE-010…013). At a celestial body it ends at the
   * surface (REQ-MAP-003).
   *
   * @param from where it starts
   * @param to where it leads
   * @param conditions what it is flown with
   * @return the leg; a place this geometry does not know leaves it unknown
   */
  @NotNull
  TravelLeg leg(
      @NotNull TravelPlace from, @NotNull TravelPlace to, @NotNull TravelConditions conditions);

  /**
   * Finds the terminals that are no stop because of what is avoided (REQ-TRADE-029): those of an
   * avoided system and those at a gateway of an avoided connection.
   *
   * @param avoided what is avoided
   * @return the terminals
   */
  @NotNull
  @Unmodifiable
  Set<UUID> avoidedTerminals(@NotNull Avoidances avoided);

  /**
   * Finds the star systems that keep a journey from visiting all of some systems: each avoided one,
   * and each one no way leads to and back from the first of the others.
   *
   * @param starSystemIds the systems, the most important first
   * @param conditions what the journey is flown with
   * @return the systems out of reach in the given order, empty when all reach each other
   */
  @NotNull
  @Unmodifiable
  List<UUID> unreachableSystems(
      @NotNull List<UUID> starSystemIds, @NotNull TravelConditions conditions);
}
