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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a save changes about one kind of setting (REQ-LOADOUT-005).
 *
 * @param written the settings that are new or differ from the stored ones
 * @param removed the stored settings of slots the save no longer names
 * @param <T> the kind of setting
 */
record SlotChanges<T extends SlotSetting<T>>(
    @NotNull @Unmodifiable List<T> written, @NotNull @Unmodifiable List<T> removed) {

  /**
   * Copies the lists.
   *
   * @param written the settings that are new or differ
   * @param removed the settings that go
   */
  SlotChanges {
    written = List.copyOf(written);
    removed = List.copyOf(removed);
  }

  /**
   * Compares the settings a save asks for with the stored ones. Another spelling of a slot is no
   * change.
   *
   * @param stored the stored settings by slot key
   * @param wanted the settings asked for by slot key
   * @param <T> the kind of setting
   * @return the difference
   */
  static <T extends SlotSetting<T>> @NotNull SlotChanges<T> between(
      @NotNull Map<String, T> stored, @NotNull Map<String, T> wanted) {
    List<T> written = new ArrayList<>();
    wanted.forEach((key, setting) -> {
      T former = stored.get(key);
      if (former == null || !setting.spelled(former.slot()).equals(former)) {
        written.add(setting);
      }
    });
    List<T> removed =
        stored.values().stream().filter(setting -> !wanted.containsKey(setting.key())).toList();
    return new SlotChanges<>(written, removed);
  }

  /**
   * Tells whether nothing changes.
   *
   * @return {@code true} when every setting stays
   */
  boolean isEmpty() {
    return written.isEmpty() && removed.isEmpty();
  }

  /**
   * Replaces the settings that are written.
   *
   * @param settings the settings to write
   * @return the changes with those settings
   */
  @NotNull
  SlotChanges<T> writing(@NotNull List<T> settings) {
    return new SlotChanges<>(settings, removed);
  }
}
