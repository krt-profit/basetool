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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The paint of a loadout (REQ-LXCH-003).
 *
 * @param itemBt the paint's id
 * @param status how it stands, or {@code null} in a dormant loadout
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeLoadoutPaintDto(
    @NotNull String itemBt, @Nullable LoadoutEntryStatus status) {}
