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

package de.greluc.krt.profit.basetool.frontend.reputation.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Frontend mirror of the backend {@code MemberReputationEntryDto}: the standing a member stored for
 * one scope of one faction (REQ-REP-002).
 *
 * @param standingId the stored {@code reputation_standing.id}
 * @param version the row's version, echoed by the next change or clear
 * @param updatedAt when the standing was last stored
 */
@DtoMirror
public record MemberReputationEntryDto(
    @NotNull UUID standingId, long version, @NotNull Instant updatedAt) {}
