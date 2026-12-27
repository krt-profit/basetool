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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One slot of a resolved loadout with the part that counts (REQ-LXCH-004).
 *
 * @param path the port names from the ship down joined with {@code /}, the key of the slot
 * @param parentPath the path of the next listed slot above it, or {@code null}
 * @param name the building blocks of its name
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param fixed whether it takes its factory part only
 * @param pathShared whether another port has the same path, so it takes no entry
 * @param part the part that counts, or {@code null} when the slot is empty or its factory part is
 *     unknown
 * @param unknownPart whether it holds a factory part the catalogue does not know
 * @param memberSet whether the part, or the emptiness, is what the member set
 * @param standIn why the factory part counts instead of what the member set, or {@code null}
 * @param mount who fires it, or {@code null} for a slot that is no top mount
 */
public record ResolvedSlotView(
    @NotNull String path,
    @Nullable String parentPath,
    @NotNull SlotName name,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    boolean fixed,
    boolean pathShared,
    @Nullable LoadoutPartDto part,
    boolean unknownPart,
    boolean memberSet,
    @Nullable StandInReason standIn,
    @Nullable WeaponMountView mount) {}
