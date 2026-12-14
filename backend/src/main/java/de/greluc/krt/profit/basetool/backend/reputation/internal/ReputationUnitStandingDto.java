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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Read DTO of one step of a scope's ladder in the unit overview, with the members who hold it
 * (REQ-REP-007).
 *
 * @param standing the step, from the catalogue
 * @param holders the in-scope members holding it, sorted by name; empty when nobody does
 */
public record ReputationUnitStandingDto(
    @NotNull MemberReputationStandingDto standing,
    @NotNull @Unmodifiable List<ReputationUnitHolderDto> holders) {}
