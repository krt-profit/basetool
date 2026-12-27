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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A shop of the game at a place of the starmap.
 *
 * @param id the shop
 * @param name the name members read (REQ-MAP-018)
 * @param gameName the name of its registry entry or entity, no game text
 * @param kind its kind, e.g. {@code WEAPON}, or {@code null}
 * @param terminalId the UEX terminal it is linked to, or {@code null}
 */
public record MapShopFacts(
    @NotNull UUID id,
    @NotNull String name,
    @NotNull String gameName,
    @Nullable String kind,
    @Nullable UUID terminalId) {}
