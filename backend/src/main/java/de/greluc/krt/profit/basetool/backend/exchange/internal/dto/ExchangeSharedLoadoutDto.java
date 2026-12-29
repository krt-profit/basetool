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
 * A shared loadout: the build, without the owner, how they got a part and any computed value
 * (REQ-LOADOUT-038, REQ-LXCH-009).
 *
 * @param name the loadout's current name
 * @param shipTypeBt the ship type
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param dormant whether the ship type carries no loadouts at present; then it has no slots
 * @param paint the paint, or {@code null} for the factory one
 * @param slots every slot in game order, each before the ones below it
 * @param weaponGroups the weapon groups, the pilot's first
 * @param entriesWithoutSlot how many entries have no slot any more
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeSharedLoadoutDto(
    @NotNull String name,
    @NotNull String shipTypeBt,
    @Nullable String buildVersion,
    boolean dormant,
    @Nullable ExchangeLoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ExchangeResolvedSlotDto> slots,
    @NotNull @Unmodifiable List<ExchangeWeaponGroupDto> weaponGroups,
    int entriesWithoutSlot) {}
