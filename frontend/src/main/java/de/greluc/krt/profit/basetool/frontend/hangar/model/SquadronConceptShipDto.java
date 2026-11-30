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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * One row of the unit overview's box „Nicht flugbereit" (REQ-HANGAR-001): a concept ship type and
 * how many of its ships the caller's scope holds, without a readiness.
 *
 * @param shipType the concept ship type
 * @param count the number of its ships in scope
 * @param grants the loaner types it grants, in name order, shown as „gewährt …"; empty when it
 *     grants none
 * @param details the owner rows of the ships in units where the caller holds officer reach, or
 *     {@code null} when the caller sees no owner details
 */
@DtoMirror
public record SquadronConceptShipDto(
    ShipTypeDto shipType,
    long count,
    List<ShipTypeDto> grants,
    @Nullable List<SquadronShipDetailDto> details) {}
