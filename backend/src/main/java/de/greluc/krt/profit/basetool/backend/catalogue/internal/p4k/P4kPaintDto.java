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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One entry of {@code paints} (contract, "Paints"): a paint item and the ships it fits, each GUID
 * with the origin the row's {@code fieldOrigins} state for it (REQ-P4K-085).
 *
 * @param itemGuid the GUID of the paint's entry in {@code items}
 * @param itemOrigin the origin of {@code itemGuid}
 * @param shipGuids the GUIDs of the ships the paint fits; empty or {@code null} when it fits none
 */
public record P4kPaintDto(
    @Nullable String itemGuid,
    @NotNull P4kValueOrigin itemOrigin,
    @Nullable List<P4kSourced<String>> shipGuids) {}
