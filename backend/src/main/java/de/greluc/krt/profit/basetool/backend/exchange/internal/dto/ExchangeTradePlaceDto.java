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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A place of a trade route (REQ-TXCH-006): the leaves of a location reference and the place's
 * starmap name.
 *
 * @param name its UEX name
 * @param uex its UEX link, absent when it is no city and no space station
 * @param guid the GUID of its starmap object, absent when it is linked to none
 * @param starmapName the English name of its starmap object, or {@code null} without one
 */
public record ExchangeTradePlaceDto(
    @NotNull String name,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable ExchangeLocationDto.UexRef uex,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable UUID guid,
    @Nullable String starmapName) {}
