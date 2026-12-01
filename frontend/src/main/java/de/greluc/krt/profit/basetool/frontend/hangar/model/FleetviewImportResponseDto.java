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

/**
 * The backend's result of a hangar ship-export import.
 *
 * @param importedCount how many ships were imported
 * @param skippedCount how many entries were skipped
 * @param duplicateCount how many entries were already in the hangar
 * @param skippedShips the names of the skipped entries
 * @param duplicateShips the names of the duplicate entries
 * @param updatedCount how many matched ships were newly locked to Pledge or took new pledge data
 * @param ambiguousShips the names that may mean several ships, with the ships to choose from
 *     (REQ-HANGAR-019)
 * @param possibleLoaners the entries of a CCU Game Fleetview upload set aside as possible loaners
 *     (REQ-HANGAR-015)
 * @param formerLoaners the member's import-locked ships without a pledge id that are probably
 *     former loaners
 * @param loanersAdded the names of the loaner types the import's reconcile added
 */
@DtoMirror
public record FleetviewImportResponseDto(
    int importedCount,
    int skippedCount,
    int duplicateCount,
    List<String> skippedShips,
    List<String> duplicateShips,
    int updatedCount,
    List<AmbiguousShipDto> ambiguousShips,
    List<PossibleLoanerDto> possibleLoaners,
    List<ShipDto> formerLoaners,
    List<String> loanersAdded) {}
