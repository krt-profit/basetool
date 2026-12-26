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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code StarmapStorageProposalDto}: a storage place the game's
 * player storage or a live UEX city or space station proposes on a starmap object (REQ-P4K-086).
 *
 * @param id the object
 * @param guid the object's P4K GUID
 * @param className the P4K class name, or {@code null}
 * @param type the object's type, or {@code null}
 * @param starSystem the folder of its star system, or {@code null}
 * @param name the English P4K name, or {@code null}; a game text
 * @param nameDe the German P4K name, or {@code null}; a game text
 * @param hiddenInStarmap whether the object is not visible (REQ-P4K-038)
 * @param storage the object's own registration, or {@code null} when the game registers none
 * @param uexPlaces the live UEX cities and space stations linked to the object, a city first
 * @param sharedBy the objects whose storage this object holds, ordered by name
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record StarmapStorageProposalDto(
    UUID id,
    UUID guid,
    String className,
    String type,
    String starSystem,
    String name,
    String nameDe,
    boolean hiddenInStarmap,
    StarmapStorageDto storage,
    List<StarmapUexPlaceDto> uexPlaces,
    List<StarmapObjectRefDto> sharedBy) {}
