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

import jakarta.validation.constraints.NotNull;

/**
 * The opt-in a member sets for showing their standings to every org unit (REQ-REP-008).
 *
 * @param shareGlobally the new value
 * @param version the version the caller last read, 0 for a member who never opted in
 */
public record MemberReputationSharingRequest(
    @NotNull Boolean shareGlobally, @NotNull Long version) {}
