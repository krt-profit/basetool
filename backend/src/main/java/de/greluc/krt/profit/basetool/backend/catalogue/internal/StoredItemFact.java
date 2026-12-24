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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One stored {@code game_item_fact} row, read without loading an entity (REQ-P4K-111).
 *
 * @param gameItemId the item the value belongs to
 * @param fact the fact
 * @param value the value in the fact's unit
 * @param p4kValueOrigin the origin of the rows the value is read from, {@code null} while
 *     unattested
 */
public record StoredItemFact(
    @NotNull UUID gameItemId,
    @NotNull GameItemFact fact,
    @NotNull Double value,
    @Nullable P4kValueOrigin p4kValueOrigin) {}
