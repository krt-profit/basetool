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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRefineryYield;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The head and the overview of a place beyond what the map already carries (REQ-MAP-015).
 *
 * @param id the object
 * @param name its name as the map objects carry it
 * @param nameDe its German game name, or {@code null}
 * @param inGame {@code false} for an object the last import no longer has, which states nothing
 *     else
 * @param armistice whether an armistice holds there, or {@code null} when UEX does not say
 * @param monitored whether the place is monitored, or {@code null} when UEX does not say
 * @param faction the faction by UEX, or {@code null}
 * @param jurisdiction the jurisdiction by the game, else by UEX, or {@code null}
 * @param jurisdictionDe the game's German name of the jurisdiction, or {@code null}
 * @param description the game's English description, or {@code null}
 * @param descriptionDe the game's German description, or {@code null}
 * @param equipment its equipment and who states it
 * @param furtherAmenities further amenities by their English names
 * @param refineryYields the yields of its refinery, best first
 */
public record StarmapPlaceDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    boolean inGame,
    @Nullable Boolean armistice,
    @Nullable Boolean monitored,
    @Nullable String faction,
    @Nullable String jurisdiction,
    @Nullable String jurisdictionDe,
    @Nullable String description,
    @Nullable String descriptionDe,
    @NotNull @Unmodifiable List<MapEquipmentFact> equipment,
    @NotNull @Unmodifiable List<String> furtherAmenities,
    @NotNull @Unmodifiable List<MapRefineryYield> refineryYields) {

  /** Copies the lists. */
  public StarmapPlaceDto {
    equipment = List.copyOf(equipment);
    furtherAmenities = List.copyOf(furtherAmenities);
    refineryYields = List.copyOf(refineryYields);
  }

  /**
   * Describes a place that is in the game.
   *
   * @param details what the catalogue knows about it
   * @return the whole answer
   */
  @NotNull
  static StarmapPlaceDto of(@NotNull MapPlaceDetails details) {
    return new StarmapPlaceDto(
        details.facts().id(),
        MapObjectNames.nameOf(details.facts()),
        details.facts().nameDe(),
        true,
        details.armistice(),
        details.monitored(),
        details.faction(),
        details.jurisdiction(),
        details.jurisdictionDe(),
        details.description(),
        details.descriptionDe(),
        details.facts().equipment(),
        details.furtherAmenities(),
        details.refineryYields());
  }

  /**
   * Describes a place the last import no longer has, of which only the head and the stock show.
   *
   * @param facts the object
   * @return an answer with its name alone
   */
  @NotNull
  static StarmapPlaceDto notInGame(@NotNull MapObjectFacts facts) {
    return new StarmapPlaceDto(
        facts.id(),
        MapObjectNames.nameOf(facts),
        facts.nameDe(),
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        List.of(),
        List.of(),
        List.of());
  }
}
