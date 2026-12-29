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
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A slot the member set in a loadout (REQ-LXCH-003). Absent optional fields are left out.
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}
 * @param itemBt the part's id, or {@code null} for a slot left explicitly empty
 * @param acquisition how the member got the part, or {@code null} for an empty slot
 * @param blueprintGuid the blueprint a crafted part was made from, or {@code null}
 * @param qualities the qualities of a crafted part that differ from 500, or {@code null} for none
 * @param status how the entry stands, or {@code null} in a dormant loadout
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeLoadoutSlotDto(
    @NotNull String slot,
    @Nullable String itemBt,
    @Nullable Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    @Nullable @Unmodifiable List<ExchangePartQualityDto> qualities,
    @Nullable LoadoutEntryStatus status) {}
