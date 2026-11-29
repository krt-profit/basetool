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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One resolved pair of the loaner matrix: a ship type and a loaner type a row of a revision names
 * for it through the confirmed mappings of its texts (REQ-HANGAR-032).
 *
 * @param shipTypeId the granting ship type, mapped from the row's ship text
 * @param loanerTypeId the loaner type, mapped from one of the row's loaner texts
 */
public record LoanerPair(@NotNull UUID shipTypeId, @NotNull UUID loanerTypeId) {}
