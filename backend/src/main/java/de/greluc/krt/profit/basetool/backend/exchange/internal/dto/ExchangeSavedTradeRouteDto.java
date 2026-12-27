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
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeJobShipDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One saved trade route of the member with its content (REQ-TXCH-017).
 *
 * @param id its id
 * @param name the member's name for it
 * @param note the member's note, or {@code null}
 * @param labelVersion the counter of name and note
 * @param contentVersion the counter of its content
 * @param lastOpenedAt when it was opened last, or saved
 * @param dataVersion the data version its snapshot was computed with
 * @param dataAt when the prices of that data were last synced, absent once other data is in force
 * @param request what it was computed for
 * @param ships the ships it counts with, one entry per ship
 * @param frozenShipValues whether some ship counts with the values it was shared with, which the
 *     request does not carry
 * @param route the snapshot
 */
public record ExchangeSavedTradeRouteDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String note,
    long labelVersion,
    long contentVersion,
    @NotNull Instant lastOpenedAt,
    @NotNull String dataVersion,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant dataAt,
    @NotNull ExchangeTradeRouteRequestDto request,
    @NotNull List<ExchangeTradeJobShipDto> ships,
    boolean frozenShipValues,
    @NotNull ExchangeTradeRouteDto route) {}
