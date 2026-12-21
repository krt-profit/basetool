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
import org.jetbrains.annotations.Nullable;

/**
 * One slot of a blueprint pool, in the shape of {@code
 * catalog-blueprint-pools.schema.json#/$defs/slot} (REQ-CATX-020).
 *
 * @param slot the slot's index in the pool's slot list
 * @param blueprintBt the Basetool id of the blueprint it names, or {@code null}
 * @param blueprintGuid the P4K GUID of the blueprint it names, or {@code null}
 * @param weight the slot's weight, or {@code null}
 */
public record ExchangeCatalogBlueprintPoolSlotDto(
    int slot, @Nullable UUID blueprintBt, @Nullable UUID blueprintGuid, @Nullable Double weight) {}
