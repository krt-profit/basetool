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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One stored {@code game_item_stat} row, read without loading an entity.
 *
 * @param gameItemId the item the value belongs to
 * @param property the stat
 * @param baseValue the base value
 * @param source where the value comes from
 * @param p4kValueOrigin the value's attested origin, {@code null} for an unattested or SC Wiki
 *     value
 */
public record StoredItemStat(
    @NotNull UUID gameItemId,
    @NotNull BlueprintStatProperty property,
    @NotNull Double baseValue,
    @NotNull GameItemStatSource source,
    @Nullable P4kValueOrigin p4kValueOrigin) {}
