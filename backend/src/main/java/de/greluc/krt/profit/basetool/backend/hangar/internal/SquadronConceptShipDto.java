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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One row of the unit overview's box „Nicht flugbereit" (REQ-HANGAR-001): a concept ship type and
 * how many of its ships the caller's scope holds. It carries no readiness, since a concept ship
 * counts in none.
 *
 * @param shipType the concept ship type
 * @param count the number of its ships in scope, at least one
 * @param grants the loaner types the type grants under the applied loaner matrix, in name order,
 *     read from the catalogue alone (REQ-HANGAR-034); empty when it grants none
 * @param details the owner rows of the ships in units where the caller holds officer reach, or
 *     {@code null} when the caller sees no owner details
 */
public record SquadronConceptShipDto(
    @NotNull ShipTypeDto shipType,
    long count,
    @NotNull List<ShipTypeDto> grants,
    @Nullable List<SquadronShipDetailDto> details) {}
