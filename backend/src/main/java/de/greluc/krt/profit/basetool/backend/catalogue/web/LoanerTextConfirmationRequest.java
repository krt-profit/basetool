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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextChoice;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The open texts an administrator selected and confirms in one step (REQ-HANGAR-028).
 *
 * @param texts the selected texts with their mappings, at least one and at most {@value
 *     LoanerTextMappings#MAX_SELECTED_TEXTS}
 */
public record LoanerTextConfirmationRequest(
    @NotNull @Size(min = 1, max = LoanerTextMappings.MAX_SELECTED_TEXTS)
        List<@Valid @NotNull LoanerTextChoice> texts) {}
