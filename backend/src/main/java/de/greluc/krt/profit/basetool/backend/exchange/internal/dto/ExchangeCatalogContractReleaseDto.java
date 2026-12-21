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
 * The release flags of a contract and its handler (REQ-CATX-021).
 *
 * @param notForRelease the contract is not for release
 * @param workInProgress the contract is work in progress
 * @param handlerNotForRelease the handler is not for release
 * @param handlerWorkInProgress the handler is work in progress
 */
public record ExchangeCatalogContractReleaseDto(
    @Nullable Boolean notForRelease,
    @Nullable Boolean workInProgress,
    @Nullable Boolean handlerNotForRelease,
    @Nullable Boolean handlerWorkInProgress) {}
