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
 * A factory part of a player ship that is no catalogue item (REQ-P4K-123). It never fits a slot and
 * no list, search or feed shows it.
 *
 * @param guid its GUID in the game files
 * @param defined whether the export defines it; it defines neither a type nor a value of one it
 *     only mounts
 * @param type its type, or {@code null}
 * @param subType its subtype, or {@code null}
 * @param size its size, or {@code null}
 */
public record LoadoutFactoryPart(
    @NotNull UUID guid,
    boolean defined,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size) {}
