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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBand;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutRow;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MoveTarget;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Lists the slots an entry or a note can move to (REQ-LOADOUT-018). */
final class MoveTargets {

  private static final String BELOW = " › ";

  private MoveTargets() {}

  /**
   * Lists every slot a member can set, in the order of the table.
   *
   * @param bands the slot table
   * @param noted the paths of the slots with a note
   * @param locale the page's language
   * @return the slots
   */
  static @NotNull List<MoveTarget> of(
      @NotNull List<LoadoutBand> bands, @NotNull Set<String> noted, @NotNull Locale locale) {
    List<MoveTarget> targets = new ArrayList<>();
    for (LoadoutBand band : bands) {
      List<String> above = new ArrayList<>();
      band.rows().stream()
          .flatMap(row -> row.members().isEmpty() ? Stream.of(row) : row.members().stream())
          .forEach(row -> {
            above.subList(Math.min(row.depth(), above.size()), above.size()).clear();
            above.add(row.name());
            if (row.changeable()) {
              targets.add(target(row, String.join(BELOW, above), noted, locale));
            }
          });
    }
    return targets;
  }

  private static @NotNull MoveTarget target(
      @NotNull LoadoutRow row,
      @NotNull String name,
      @NotNull Set<String> noted,
      @NotNull Locale locale) {
    String path = row.slot().path();
    ResolvedEntryDto entry = row.slot().entry();
    return new MoveTarget(path, name, entry != null, partOf(entry, locale), noted.contains(path));
  }

  private static @Nullable String partOf(@Nullable ResolvedEntryDto entry, @NotNull Locale locale) {
    return entry == null || entry.part() == null ? null : entry.part().displayName(locale);
  }
}
