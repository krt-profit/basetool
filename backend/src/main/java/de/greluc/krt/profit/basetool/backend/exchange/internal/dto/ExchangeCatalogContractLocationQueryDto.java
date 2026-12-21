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

import org.jetbrains.annotations.Nullable;

/**
 * A location query a contract binds, an opaque link into the location queries the catalogue does
 * not hold (REQ-CATX-021).
 *
 * @param variable the mission variable the query fills
 * @param placeholder the name mission texts use for the variable
 * @param level the layer the query sits on
 * @param queryGuid the GUID of the location query
 */
public record ExchangeCatalogContractLocationQueryDto(
    @Nullable String variable,
    @Nullable String placeholder,
    @Nullable String level,
    @Nullable String queryGuid) {}
