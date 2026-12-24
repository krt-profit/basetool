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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A shop at a place (REQ-MAP-018).
 *
 * @param id the shop, with which its items are read
 * @param name its name
 * @param kind the kind of the game's shop, e.g. {@code WEAPON}, or {@code null}
 * @param terminalKind what its UEX terminal is for, or {@code null} for a shop without prices
 * @param itemCount how many items it lists, or {@code null} for one that shows by name only
 */
public record StarmapShopDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String kind,
    @Nullable MapTerminalKind terminalKind,
    @Nullable Integer itemCount) {}
