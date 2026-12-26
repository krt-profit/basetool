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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An object of the starmap with everything the page searches and filters by (REQ-MAP-013).
 *
 * @param id the object
 * @param name the English name
 * @param nameDe the German name, or {@code null} when the game has none
 * @param storagePlace the curated name of its storage place, or {@code null} without one
 * @param uexNames how UEX names the places linked to it
 * @param kind its kind
 * @param body which celestial body it is, or {@code null} for any other object
 * @param position its position, or {@code null}
 * @param radius the radius of a body's surface in whole metres, or {@code null}
 * @param surfaceType how a planet or moon is drawn (REQ-P4K-118), or {@code null}
 * @param bodyId the planet or moon it belongs to, or {@code null} when it stands free
 * @param drawn whether the map draws it; otherwise only the list and the search name it
 * @param mark what the map says about it, or {@code null}
 * @param shownAtFirst whether it shows before the member switches its kind (REQ-MAP-010)
 * @param equipment its equipment
 * @param terminals its terminals
 * @param shops its shops
 * @param tradeCount how many of its terminals trade commodities
 * @param shopCount how many shops it has besides them
 */
public record StarmapObjectDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable String storagePlace,
    @NotNull @Unmodifiable List<MapUexName> uexNames,
    @NotNull MapObjectKind kind,
    @Nullable CelestialBody body,
    @Nullable StarmapPositionDto position,
    @Nullable Long radius,
    @Nullable SurfaceType surfaceType,
    @Nullable UUID bodyId,
    boolean drawn,
    @Nullable MapObjectMark mark,
    boolean shownAtFirst,
    @NotNull @Unmodifiable List<MapEquipment> equipment,
    @NotNull @Unmodifiable List<MapTerminalFacts> terminals,
    @NotNull @Unmodifiable List<MapShopFacts> shops,
    int tradeCount,
    int shopCount) {}
