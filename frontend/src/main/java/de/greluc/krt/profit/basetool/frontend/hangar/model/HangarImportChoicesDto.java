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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * The member's choices of a hangar import, relayed with a repeated import of the same file: a ship
 * for each ambiguous name (REQ-HANGAR-019) and the possible loaners to import as own ships
 * (REQ-HANGAR-015).
 *
 * @param choices one ship type per ambiguous upload name
 * @param importAsOwned the possible loaner types whose set-aside entry the member imports as an own
 *     ship, or {@code null} for none
 */
@DtoMirror
public record HangarImportChoicesDto(
    List<HangarImportChoiceDto> choices, List<UUID> importAsOwned) {}
