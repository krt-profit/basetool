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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A quantum drive.
 *
 * @param uexId its UEX id, or {@code null} when it has none
 * @param name its short English name
 * @param size its size, or {@code null} when unknown
 * @param itemClass its component class, or {@code null} when unknown
 * @param grade its grade, or {@code null} when unknown
 */
public record CatalogueTradeDrive(
    @Nullable Integer uexId,
    @NotNull String name,
    @Nullable Integer size,
    @Nullable ShipComponentClass itemClass,
    @Nullable String grade) {}
