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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocalisedNames;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Frontend mirror of the backend {@code ItemLoadoutPortDto}: one port of an item's own default
 * loadout from the game files (REQ-P4K-101).
 *
 * @param name the port's name in the game files
 * @param displayName the English display name, or {@code null}
 * @param displayNameDe the German display name, or {@code null}
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param types the item types it takes, each {@code Type} or {@code Type.SubType}
 * @param fixed whether the game marks the port {@code uneditable}
 * @param occupant the item it holds from the factory, or {@code null} when it holds none
 * @param ports the nested ports in game order
 */
@DtoMirror
public record ItemLoadoutPortDto(
    String name,
    @Nullable String displayName,
    @Nullable String displayNameDe,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @Unmodifiable List<String> types,
    boolean fixed,
    @Nullable ItemLoadoutOccupantDto occupant,
    @Unmodifiable List<ItemLoadoutPortDto> ports) {

  /**
   * Copies the lists; an absent one reads as empty.
   *
   * @param name the port's name in the game files
   * @param displayName the English display name
   * @param displayNameDe the German display name
   * @param minSize the smallest item size it takes
   * @param maxSize the largest item size it takes
   * @param types the item types it takes, or {@code null}
   * @param fixed whether the game marks the port {@code uneditable}
   * @param occupant the item it holds from the factory
   * @param ports the nested ports, or {@code null}
   */
  public ItemLoadoutPortDto {
    types = types == null ? List.of() : List.copyOf(types);
    ports = ports == null ? List.of() : List.copyOf(ports);
  }

  /**
   * Returns the name a member reads: the display name under the game-text language policy, else the
   * port's name in the game files.
   *
   * @param locale the page locale
   * @return the port's name
   */
  @NotNull
  public String label(@NotNull Locale locale) {
    String shown = LocalisedNames.display(displayName, displayNameDe, locale);
    return shown == null || shown.isBlank() ? name : shown;
  }

  /**
   * Returns whether the port takes exactly one item size.
   *
   * @return {@code true} when both sizes are known and equal
   */
  public boolean singleSize() {
    return minSize != null && minSize.equals(maxSize);
  }
}
