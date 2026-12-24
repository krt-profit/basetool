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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue knows about one object of the starmap.
 *
 * @param id the object, which is also the id of its storage place
 * @param systemId the UEX star system it lies in, or {@code null} when none is known
 * @param type the game's object type, e.g. {@code Outpost_InvalidQT}, or {@code null}
 * @param navIcon the game's navigation icon, e.g. {@code LandingZone}, or {@code null} while the
 *     import states none
 * @param className the record's name, or {@code null}
 * @param name the English game name, or {@code null}
 * @param nameDe the German game name, or {@code null}
 * @param storagePlace the curated name of its storage place, or {@code null} without one
 * @param position its position, or {@code null}
 * @param bodyRadius the radius of a celestial body's surface in metres, or {@code null}
 * @param surfaceType how a planet or moon is drawn, or {@code null}
 * @param visibility whether players see it
 * @param station the space station it is linked to
 * @param uexNames the names of the UEX places linked to it
 * @param equipment its equipment and who states it
 * @param terminals the live terminals at it that no admin hid
 * @param shops the shops the last import has at it
 */
public record MapObjectFacts(
    @NotNull UUID id,
    @Nullable UUID systemId,
    @Nullable String type,
    @Nullable String navIcon,
    @Nullable String className,
    @Nullable String name,
    @Nullable String nameDe,
    @Nullable String storagePlace,
    @Nullable StarmapPosition position,
    @Nullable Double bodyRadius,
    @Nullable SurfaceType surfaceType,
    @NotNull MapObjectVisibility visibility,
    @NotNull MapStationLink station,
    @NotNull @Unmodifiable List<MapUexName> uexNames,
    @NotNull @Unmodifiable List<MapEquipmentFact> equipment,
    @NotNull @Unmodifiable List<MapTerminalFacts> terminals,
    @NotNull @Unmodifiable List<MapShopFacts> shops) {

  /** Copies the lists. */
  public MapObjectFacts {
    uexNames = List.copyOf(uexNames);
    equipment = List.copyOf(equipment);
    terminals = List.copyOf(terminals);
    shops = List.copyOf(shops);
  }

  /**
   * Returns what decides whether the starmap shows the object.
   *
   * @return its presence
   */
  @NotNull
  public MapObjectPresence presence() {
    return new MapObjectPresence(id, systemId, visibility, position != null, linked(), storage());
  }

  /**
   * Whether a UEX place is linked to the object.
   *
   * @return {@code true} with at least one link
   */
  public boolean linked() {
    return !uexNames.isEmpty();
  }

  /**
   * Whether the object is a storage place.
   *
   * @return {@code true} when stock can lie at it
   */
  public boolean storage() {
    return storagePlace != null;
  }
}
