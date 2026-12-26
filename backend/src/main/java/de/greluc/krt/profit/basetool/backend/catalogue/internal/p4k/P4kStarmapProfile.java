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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the catalogue states about a starmap object beside its place in the tree (REQ-P4K-034).
 *
 * @param navIcon the game's navigation icon, e.g. {@code LandingZone}
 * @param amenities the names of its amenities in the catalogue's order, repeats included; empty for
 *     an object without any, the absent value when a name cannot be read
 * @param affiliation the record name of its faction, e.g. {@code headhunters}
 * @param jurisdiction the record name of its jurisdiction, e.g. {@code crusaderindustries}
 * @param jurisdictionName the public English name of its jurisdiction
 * @param jurisdictionNameDe the public German name of its jurisdiction
 * @param bodyRadius the radius of a celestial body's surface in metres
 * @param description the localised description, a game text
 */
public record P4kStarmapProfile(
    @NotNull P4kSourced<String> navIcon,
    @NotNull P4kSourced<List<String>> amenities,
    @NotNull P4kSourced<String> affiliation,
    @NotNull P4kSourced<String> jurisdiction,
    @NotNull P4kSourced<String> jurisdictionName,
    @NotNull P4kSourced<String> jurisdictionNameDe,
    @NotNull P4kSourced<Double> bodyRadius,
    @Nullable P4kLocalisedText description) {

  /** The profile of an object nothing is stated about. */
  public static final P4kStarmapProfile UNSTATED =
      new P4kStarmapProfile(
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          null);
}
