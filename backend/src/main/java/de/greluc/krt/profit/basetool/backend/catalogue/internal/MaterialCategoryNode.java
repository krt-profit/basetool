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

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One commodity category with its place in the tree.
 *
 * @param id the category's id
 * @param name the category's name
 * @param parentId the category above it, or {@code null} for a top-level one
 * @param offered whether a picker offers it, so neither stamped by the P4K sweep nor hidden
 *     (REQ-P4K-013)
 */
public record MaterialCategoryNode(
    UUID id, String name, @Nullable UUID parentId, boolean offered) {}
