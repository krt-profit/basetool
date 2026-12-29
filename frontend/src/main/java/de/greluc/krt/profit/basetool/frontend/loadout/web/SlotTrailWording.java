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

import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotStep;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Words a slot outside the slot table, with the slots above it, by the names of the table. */
@Component
@RequiredArgsConstructor
public class SlotTrailWording {

  private final SlotNames names;

  /**
   * Names a slot after the slots above it.
   *
   * @param trail the slots from the topmost one down to the slot
   * @param locale the page's language
   * @return the names from the topmost slot down, empty for an empty trail
   */
  public @NotNull String text(@NotNull List<SlotStep> trail, @NotNull Locale locale) {
    return trail.stream()
        .map(slot -> names.of(slot, locale).text())
        .collect(Collectors.joining(SlotTrails.BELOW));
  }
}
