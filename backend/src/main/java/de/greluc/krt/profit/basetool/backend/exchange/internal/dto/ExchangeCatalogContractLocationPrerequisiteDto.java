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
 * A location prerequisite of a contract (REQ-CATX-021).
 *
 * @param variable the mission variable the prerequisite reads
 * @param placeholder the name mission texts use for the variable
 * @param level the layer the prerequisite sits on
 * @param locationLevelType the level of the location it requires
 */
public record ExchangeCatalogContractLocationPrerequisiteDto(
    @Nullable String variable,
    @Nullable String placeholder,
    @Nullable String level,
    @Nullable String locationLevelType) {}
