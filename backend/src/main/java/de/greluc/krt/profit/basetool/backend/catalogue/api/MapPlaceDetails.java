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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue knows about one starmap object beyond what the map shows (REQ-MAP-015).
 *
 * @param facts the object
 * @param armistice whether an armistice holds there, or {@code null} when UEX does not say
 * @param monitored whether the place is monitored, or {@code null} when UEX does not say
 * @param faction the faction by UEX, or {@code null}
 * @param jurisdiction the jurisdiction by the game, else by UEX, or {@code null}
 * @param jurisdictionDe the game's German name of the jurisdiction, or {@code null}
 * @param description the game's English description, or {@code null}
 * @param descriptionDe the game's German description, or {@code null}
 * @param furtherAmenities the amenities of the game that no {@link MapEquipment} stands for, by
 *     their English names
 * @param refineryYields the yields of the refinery, best first; empty without one
 */
public record MapPlaceDetails(
    @NotNull MapObjectFacts facts,
    @Nullable Boolean armistice,
    @Nullable Boolean monitored,
    @Nullable String faction,
    @Nullable String jurisdiction,
    @Nullable String jurisdictionDe,
    @Nullable String description,
    @Nullable String descriptionDe,
    @NotNull @Unmodifiable List<String> furtherAmenities,
    @NotNull @Unmodifiable List<MapRefineryYield> refineryYields) {

  /** Copies the lists. */
  public MapPlaceDetails {
    furtherAmenities = List.copyOf(furtherAmenities);
    refineryYields = List.copyOf(refineryYields);
  }
}
