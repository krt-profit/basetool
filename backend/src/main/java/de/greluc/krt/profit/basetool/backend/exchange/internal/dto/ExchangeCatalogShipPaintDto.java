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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A paint that fits a ship type, in the shape of {@code catalog-ships.schema.json#/$defs/paint}
 * (REQ-CATX-024).
 *
 * @param itemBt the Basetool id of the paint item, a row of the items domain
 * @param itemGuid the paint item's P4K GUID, or {@code null}
 */
public record ExchangeCatalogShipPaintDto(@NotNull UUID itemBt, @Nullable UUID itemGuid) {}
