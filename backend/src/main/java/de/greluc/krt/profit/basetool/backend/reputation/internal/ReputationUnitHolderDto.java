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

import org.jetbrains.annotations.NotNull;

/**
 * Read DTO of one member who holds a standing in the unit overview (REQ-REP-007).
 *
 * @param name the member's display name, or the username when the member set none
 * @param unitMember {@code false} for a member outside the caller's reach who is listed because
 *     they share their standings with every org unit (REQ-REP-008)
 */
public record ReputationUnitHolderDto(@NotNull String name, boolean unitMember) {}
