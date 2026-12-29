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
 * One of the member's loadouts with the part that counts on every slot, without a computed value
 * (REQ-LXCH-004).
 *
 * @param loadoutId the opaque loadout id
 * @param shipId the member's own ship it belongs to, or {@code null} on a loaner
 * @param loanerId the loaner it belongs to, or {@code null} on an own ship
 * @param version the counter of name and link
 * @param slotsVersion the counter of slots, paint and weapon assignment
 * @param activeVersion the counter of the ship's active mark
 * @param paint its paint, or {@code null} for the factory one
 * @param slots every slot in game order, each before the ones below it
 * @param weaponGroups the weapon groups, the pilot's first
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeResolvedLoadoutDto(
    @NotNull String loadoutId,
    @Nullable String shipId,
    @Nullable String loanerId,
    long version,
    long slotsVersion,
    long activeVersion,
    @Nullable ExchangeLoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ExchangeResolvedSlotDto> slots,
    @NotNull @Unmodifiable List<ExchangeWeaponGroupDto> weaponGroups) {}
