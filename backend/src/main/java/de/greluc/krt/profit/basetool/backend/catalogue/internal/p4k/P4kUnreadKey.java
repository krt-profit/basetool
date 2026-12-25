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

import org.jetbrains.annotations.NotNull;

/**
 * The rows of a dataset that name no record, because their key cannot be read (REQ-P4K-003).
 *
 * @param kind the kind the dataset belongs to
 * @param dataset the dataset path, e.g. {@code configurations.durability}
 * @param field the key field
 * @param rows how many rows of the dataset lack it
 */
public record P4kUnreadKey(
    @NotNull P4kKind kind, @NotNull String dataset, @NotNull String field, int rows) {}
