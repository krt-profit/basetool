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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code StarmapPlaceDto}: the head and the overview of a place
 * (REQ-MAP-015).
 *
 * @param id the object
 * @param name its name as the map objects carry it
 * @param nameDe its German game name, or {@code null}
 * @param inGame {@code false} for an object the last import no longer has, which states nothing
 *     else
 * @param armistice whether an armistice holds there, or {@code null} when unknown
 * @param monitored whether the place is monitored, or {@code null} when unknown
 * @param faction the faction, or {@code null}
 * @param jurisdiction the jurisdiction, or {@code null}
 * @param jurisdictionDe the German name of the jurisdiction, or {@code null}
 * @param description the game's English description, or {@code null}
 * @param descriptionDe the game's German description, or {@code null}
 * @param equipment its equipment and who states it
 * @param furtherAmenities further amenities by their English names
 * @param refineryYields the yields of its refinery, best first
 */
@DtoMirror
public record StarmapPlaceDto(
    UUID id,
    String name,
    @Nullable String nameDe,
    boolean inGame,
    @Nullable Boolean armistice,
    @Nullable Boolean monitored,
    @Nullable String faction,
    @Nullable String jurisdiction,
    @Nullable String jurisdictionDe,
    @Nullable String description,
    @Nullable String descriptionDe,
    List<MapEquipmentFact> equipment,
    List<String> furtherAmenities,
    List<MapRefineryYield> refineryYields) {}
