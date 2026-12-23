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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code StarmapObjectDto}: an object of the starmap with everything
 * the page searches and filters by (REQ-MAP-013).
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
 * @param surfaceType how a planet or moon is drawn, or {@code null}
 * @param bodyId the planet or moon it belongs to, or {@code null} when it stands free
 * @param drawn whether the map draws it; otherwise only the list and the search name it
 * @param mark what the map says about it, or {@code null}
 * @param shownAtFirst whether it shows before the member switches its kind
 * @param equipment its equipment
 * @param terminals its terminals
 * @param shops its shops
 * @param tradeCount how many of its terminals trade commodities
 * @param shopCount how many shops it has besides them
 */
@DtoMirror
public record StarmapObjectDto(
    UUID id,
    String name,
    @Nullable String nameDe,
    @Nullable String storagePlace,
    List<MapUexName> uexNames,
    @BackendEnumAsString("starmap.kind") String kind,
    @Nullable @BackendEnumAsString("starmap.body") String body,
    @Nullable StarmapPositionDto position,
    @Nullable Long radius,
    @Nullable @BackendEnumAsString String surfaceType,
    @Nullable UUID bodyId,
    boolean drawn,
    @Nullable @BackendEnumAsString("starmap.mark") String mark,
    boolean shownAtFirst,
    List<String> equipment,
    List<MapTerminalFacts> terminals,
    List<MapShopFacts> shops,
    int tradeCount,
    int shopCount) {}
