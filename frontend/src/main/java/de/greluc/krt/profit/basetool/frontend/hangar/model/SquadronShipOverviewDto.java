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

/**
 * One ship type on the unit hangar overview (REQ-HANGAR-001).
 *
 * @param shipType the ship type
 * @param count how many ships of the type the scope holds, its loaners included
 * @param fittedCount how many of them are fitted
 * @param loanerCount how many of them are loaners, shown as „davon n Loaner"
 * @param details the owner rows, or {@code null} when the caller sees no owner details
 */
@DtoMirror
public record SquadronShipOverviewDto(
    ShipTypeDto shipType,
    long count,
    long fittedCount,
    long loanerCount,
    List<SquadronShipDetailDto> details) {}
