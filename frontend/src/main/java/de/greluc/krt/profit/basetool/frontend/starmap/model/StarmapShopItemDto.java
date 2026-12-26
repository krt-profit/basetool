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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code StarmapShopItemDto}: an item a shop lists (REQ-MAP-018).
 *
 * @param itemId the item
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param buyPrice what a member pays in aUEC, or {@code null} when it is unknown
 * @param sellPrice what a member gets in aUEC, or {@code null} when it is unknown
 * @param reportedAt when the prices were reported, or {@code null}
 * @param old whether a price is known and its report is too old or has no time
 */
@DtoMirror
public record StarmapShopItemDto(
    UUID itemId,
    String name,
    @Nullable String nameDe,
    @Nullable Double buyPrice,
    @Nullable Double sellPrice,
    @Nullable Instant reportedAt,
    boolean old) {}
