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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One pair of the column „Loaner" on {@code /ship-data} (REQ-ADMIN-001): the granting type shows
 * the loaner under „Gewährt", the loaner type shows the granting type under „Loaner für".
 *
 * @param shipType the granting type
 * @param loanerType the loaner type
 * @param mark where the pair comes from, for an administrator; {@code null} for a member, who reads
 *     only the pairs that grant now
 */
public record ShipTypeLoanerPairDto(
    @NotNull LoanerTypeDto shipType,
    @NotNull LoanerTypeDto loanerType,
    @Nullable LoanerPairMark mark) {}
