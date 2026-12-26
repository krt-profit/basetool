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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.model.CircleLoadoutDto;
import java.util.Locale;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/** Renders the window in which a circle reads a member's loadout (REQ-LOADOUT-035). */
@Component
@RequiredArgsConstructor
class CircleLoadoutWindow {

  private final LoadoutReadings readings;

  /**
   * Fills the window. One the reader may no longer see leaves only the notice that closes it.
   *
   * @param model receives {@code shown} and what {@link LoadoutReadings} fills
   * @param loadout reads the loadout
   * @param locale the page's language
   * @return the content of the window
   */
  @NotNull
  String render(
      @NotNull Model model,
      @NotNull Supplier<@Nullable CircleLoadoutDto> loadout,
      @NotNull Locale locale) {
    try {
      CircleLoadoutDto shown = loadout.get();
      if (shown != null) {
        model.addAttribute("shown", shown);
        readings.fill(model, shown, locale);
      }
    } catch (BackendServiceException refused) {
      SectionFallback.rethrowHandOff(refused);
      if (!withheld(refused.getStatusCode())) {
        throw refused;
      }
    }
    return "loadout/fragments/circle-loadout :: window";
  }

  private static boolean withheld(int status) {
    return status == HttpStatus.NOT_FOUND.value() || status == HttpStatus.FORBIDDEN.value();
  }
}
