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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * An admin's mapping of one loaner matrix text, relayed to the backend (REQ-HANGAR-027).
 *
 * @param version the text's counter the page last showed
 * @param shipTypeIds the ship types the text maps to, at least one and at most {@value
 *     #MAX_SHIP_TYPES}
 */
@DtoMirror
public record LoanerTextMappingRequest(
    @NotNull Long version,
    @NotNull @Size(min = 1, max = LoanerTextMappingRequest.MAX_SHIP_TYPES)
        List<@NotNull UUID> shipTypeIds) {

  /** Most ship types one text maps to, the backend's own cap. */
  public static final int MAX_SHIP_TYPES = 20;
}
