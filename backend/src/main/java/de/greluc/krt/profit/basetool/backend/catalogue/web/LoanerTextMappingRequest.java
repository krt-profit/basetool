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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * An administrator's mapping of one text of the loaner matrix: confirming an open text, changing a
 * confirmed one or mapping an ignored one (REQ-HANGAR-027).
 *
 * @param version the text's counter the administrator last saw
 * @param shipTypeIds the ship types the text maps to, at least one and at most {@value
 *     LoanerTextMappings#MAX_SHIP_TYPES}
 */
public record LoanerTextMappingRequest(
    @NotNull Long version,
    @NotNull @Size(min = 1, max = LoanerTextMappings.MAX_SHIP_TYPES)
        List<@NotNull UUID> shipTypeIds) {}
