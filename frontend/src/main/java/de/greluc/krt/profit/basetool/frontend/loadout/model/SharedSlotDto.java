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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One listed slot of a shared loadout with the part that counts (REQ-LOADOUT-038).
 *
 * @param path the port names from the ship down joined with {@code /}
 * @param parentPath the path of the next listed slot above it, or {@code null}
 * @param name the building blocks of its name
 * @param group the group it is listed under
 * @param displayName the English display name, a game text, or {@code null}
 * @param displayNameDe the German display name, a game text, or {@code null}
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param fixed whether it takes its factory part only
 * @param origin where the part that counts comes from
 * @param part the part that counts, or {@code null} when the slot is empty or its factory part is
 *     unknown
 * @param unknownPart whether it holds a factory part the catalogue does not know
 * @param entry what the owner set, or {@code null} without an entry
 * @param weaponAssignment who fires it where the owner said so, or {@code null}
 * @param deviates whether an entry that counts puts another part here than the factory one
 */
@DtoMirror
public record SharedSlotDto(
    @NotNull String path,
    @Nullable String parentPath,
    @NotNull SlotName name,
    @NotNull LoadoutSlotGroup group,
    @Nullable String displayName,
    @Nullable String displayNameDe,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    boolean fixed,
    @NotNull PartOrigin origin,
    @Nullable LoadoutPartDto part,
    boolean unknownPart,
    @Nullable SharedEntryDto entry,
    @Nullable WeaponAssignment weaponAssignment,
    boolean deviates) {

  /**
   * Gives the slot the form the slot table reads; a reader can assign nothing.
   *
   * @return the slot
   */
  @NotNull
  ResolvedSlotDto resolved() {
    return new ResolvedSlotDto(
        path,
        parentPath,
        name,
        group,
        displayName,
        displayNameDe,
        minSize,
        maxSize,
        fixed,
        false,
        origin,
        part,
        unknownPart,
        entry == null ? null : entry.resolved(),
        false,
        weaponAssignment,
        deviates);
  }
}
