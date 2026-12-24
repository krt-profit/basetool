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

/**
 * An item a loadout port takes, or might take (REQ-P4K-103).
 *
 * @param item the item's facts
 * @param factoryOccupant whether the port holds it from the factory
 * @param fit the verdict of the fit rule, never one that refuses the item
 */
public record LoadoutCandidate(
    @NotNull LoadoutItem item, boolean factoryOccupant, @NotNull LoadoutFit fit) {}
