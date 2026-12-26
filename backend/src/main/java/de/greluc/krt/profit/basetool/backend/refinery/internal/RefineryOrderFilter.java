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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The filters of a paged refinery-order list, combined as AND (REQ-REFINERY-019, REQ-REFINERY-031).
 *
 * @param statuses the statuses to list; {@code null} or empty means every status
 * @param readyOnly {@code true} to keep only orders whose end is unknown or has passed
 * @param query the search over names, location, method and materials; {@code null} or blank means
 *     no search
 * @param locationId the storage place the orders are at, or {@code null} for every place
 */
public record RefineryOrderFilter(
    @Nullable List<RefineryOrderStatus> statuses,
    boolean readyOnly,
    @Nullable String query,
    @Nullable UUID locationId) {}
