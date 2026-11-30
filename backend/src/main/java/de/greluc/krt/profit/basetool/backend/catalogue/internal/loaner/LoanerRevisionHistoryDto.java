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
 * One kept revision as the revision history of the page „Loaner-Matrix" lists it (REQ-HANGAR-026,
 * REQ-HANGAR-033, REQ-HANGAR-039).
 *
 * @param revision the revision without its raw body
 * @param state „Wartet", „Angewendet" or „Früher angewendet", or {@code null} for a revision that
 *     was never applied and no longer waits
 * @param lastApplied when and how it was last applied, or {@code null} when it never was
 * @param applicable whether „Diese Revision anwenden" may put it in force again: it is neither in
 *     force nor pending and every text of it is resolved
 */
public record LoanerRevisionHistoryDto(
    @NotNull LoanerMatrixRevisionDto revision,
    @Nullable LoanerRevisionState state,
    @Nullable LoanerApplicationDto lastApplied,
    boolean applicable) {}
