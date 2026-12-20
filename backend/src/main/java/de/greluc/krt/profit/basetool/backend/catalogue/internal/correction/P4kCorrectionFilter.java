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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * What the corrections list shows (REQ-P4K-093): the live or the lifted corrections, narrowed by
 * every filter that is set.
 *
 * @param lifted {@code true} for the lifted corrections, else the live ones
 * @param source the source, or {@code null} for both
 * @param kind the kind, or {@code null} for every kind
 * @param recordGuid the record GUID, or {@code null} for every record
 * @param fieldPath the exact path text, or {@code null} for every path
 */
public record P4kCorrectionFilter(
    boolean lifted,
    @Nullable P4kCorrectionSource source,
    @Nullable P4kKind kind,
    @Nullable UUID recordGuid,
    @Nullable String fieldPath) {}
