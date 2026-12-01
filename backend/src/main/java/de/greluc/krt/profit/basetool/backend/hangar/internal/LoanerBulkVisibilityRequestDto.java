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

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Write payload that hides or shows the loaners of a selection of one member's hangar entries
 * (REQ-HANGAR-044); the ships of the selection are skipped.
 *
 * @param shipIds the selected entries, 1 to {@link ShipBulkOrgUnitRequestDto#MAX_SHIPS}
 * @param hidden {@code true} to hide the selected loaners, {@code false} to show them again
 */
public record LoanerBulkVisibilityRequestDto(
    @NotNull @NotEmpty @Size(max = ShipBulkOrgUnitRequestDto.MAX_SHIPS) List<@NotNull UUID> shipIds,
    @NotNull Boolean hidden) {}
