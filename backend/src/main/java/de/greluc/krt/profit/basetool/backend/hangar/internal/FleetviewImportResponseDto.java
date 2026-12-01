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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import java.util.List;

/**
 * Response DTO for the Fleetview JSON import endpoint.
 *
 * <p>Returns import statistics and lists of ships that could not be processed, so the user can take
 * corrective action (e.g. run a UEX sync or rename ships manually).
 *
 * @param importedCount ships created
 * @param skippedCount distinct ship names that matched no ship type the pickers offer, or no ship
 *     could be added for (REQ-P4K-080)
 * @param duplicateCount upload entries matched to a ship already in the hangar
 * @param skippedShips those ship names
 * @param duplicateShips reserved, always empty
 * @param updatedCount matched ships newly locked to {@code PLEDGE} or whose pledge data changed
 * @param ambiguousShips the distinct ship names that may mean several ships and carried no choice,
 *     with the ships to choose from (REQ-HANGAR-019)
 * @param possibleLoaners the entries of a CCU Game Fleetview upload set aside as possible loaners,
 *     one per type, in name order; they count in no other figure (REQ-HANGAR-015)
 * @param formerLoaners the member's import-locked ships without a pledge id that the upload leaves
 *     unexplained, of a possible loaner type it set aside or of a loaner type its reconcile added,
 *     by type and name (REQ-HANGAR-015)
 * @param loanersAdded the names of the loaner types the import's reconcile added, in name order
 */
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
