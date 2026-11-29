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
 * The revision that waits, as the banner „Loaner-Matrix wartet" names it (REQ-HANGAR-033).
 *
 * @param revision the newest kept revision, never applied
 * @param reason why it waits
 * @param openTexts how many of its distinct texts are neither confirmed nor ignored
 * @param inForce the revision that holds until then, or {@code null} before the first applied one
 */
public record LoanerMatrixWaitingDto(
    @NotNull LoanerMatrixRevisionDto revision,
    @NotNull LoanerWaitingReason reason,
    int openTexts,
    @Nullable LoanerMatrixRevisionDto inForce) {}
