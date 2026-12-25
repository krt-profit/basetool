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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One of the member's loadouts in the exchange feed: what is stored, never a computed value
 * (REQ-LXCH-003). Absent optional fields are left out.
 *
 * @param loadoutId the opaque loadout id
 * @param externalId the calling installation's id for the loadout, or {@code null} until it links
 *     one
 * @param shipId the member's own ship it belongs to, or {@code null} on a loaner
 * @param loanerId the loaner it belongs to, or {@code null} on an own ship
 * @param name its name
 * @param erkulUrl its link to erkul.games, or {@code null}
 * @param build the Build its slots were last saved against, or {@code null}
 * @param version the counter of name and link
 * @param slotsVersion the counter of slots, paint and weapon assignment
 * @param activeVersion the counter of the ship's active mark
 * @param active whether it is the ship's active loadout
 * @param shared whether a share code opens it
 * @param shareCode the code, or {@code null} for a client that may not share, or without a share
 * @param dormant whether the ship's type carries no loadouts at present
 * @param paint its paint, or {@code null} for the factory one
 * @param slots the slots the member set, by path
 * @param assignments the weapon assignments the member set, by path
 * @param notes the mark of its notes, or {@code null} for a client that may not read them
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeLoadoutDto(
    @NotNull String loadoutId,
    @Nullable String externalId,
    @Nullable String shipId,
    @Nullable String loanerId,
    @NotNull String name,
    @Nullable String erkulUrl,
    @Nullable String build,
    long version,
    long slotsVersion,
    long activeVersion,
    boolean active,
    boolean shared,
    @Nullable String shareCode,
    boolean dormant,
    @Nullable ExchangeLoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ExchangeLoadoutSlotDto> slots,
    @NotNull @Unmodifiable List<ExchangeSlotAssignmentDto> assignments,
    @Nullable ExchangeLoadoutNotesDto notes) {}
