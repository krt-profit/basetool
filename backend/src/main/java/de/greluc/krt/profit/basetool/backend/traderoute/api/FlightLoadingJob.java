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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One purchase or sale of one commodity by one ship at one stop of a flight (REQ-TRADE-139). Prices
 * are aUEC per SCU.
 *
 * @param id its id
 * @param stop the position of the stop, counted from zero
 * @param ship the number of the ship, counted from zero
 * @param commodityId the commodity
 * @param commodityName its name, or {@code null} when the catalogue no longer has it
 * @param side whether it is bought or sold
 * @param plannedScu the planned quantity
 * @param plannedPrice the planned price
 * @param actualScu what was traded, or {@code null} while the job is not ticked
 * @param actualPrice the actual price, or {@code null} while the job is not ticked
 * @param version the version a write has to name
 * @param tickedBy who ticked it, or {@code null} while it is open, in a member's own flight and
 *     once the account is gone
 */
public record FlightLoadingJob(
    @NotNull UUID id,
    int stop,
    int ship,
    @NotNull UUID commodityId,
    @Nullable String commodityName,
    @NotNull TradeSide side,
    int plannedScu,
    @NotNull BigDecimal plannedPrice,
    @Nullable Integer actualScu,
    @Nullable BigDecimal actualPrice,
    long version,
    @Nullable UserReferenceDto tickedBy) {}
