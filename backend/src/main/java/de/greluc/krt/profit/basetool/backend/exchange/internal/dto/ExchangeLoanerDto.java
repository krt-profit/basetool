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
 * One of the member's loaners in the exchange's loaner feed (REQ-XCH-058): no name, insurance,
 * origin or purchase data. Absent optional fields are left out.
 *
 * @param loanerId the opaque id of the held loaner, the loaner row's id
 * @param version the loaner's version
 * @param shipType the loaner type, with its id as {@code bt}
 * @param grantedBy the distinct types of the member's own ships that grant the loaner, sorted by
 *     name
 * @param location the location, or {@code null} when the loaner has none
 * @param fitted whether the loaner is fitted
 * @param orgUnit the org unit the loaner belongs to, or {@code null} when it has none
 * @param orgUnitVersion the counter of the loaner's org unit
 * @param hidden whether the member or an administrator hid the loaner
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeLoanerDto(
    @NotNull String loanerId,
    long version,
    @NotNull ExchangeItemRefDto shipType,
    @NotNull @Unmodifiable List<ExchangeItemRefDto> grantedBy,
    @Nullable ExchangeLocationDto location,
    boolean fitted,
    @Nullable ExchangeOrgUnitDto orgUnit,
    long orgUnitVersion,
    boolean hidden) {}
