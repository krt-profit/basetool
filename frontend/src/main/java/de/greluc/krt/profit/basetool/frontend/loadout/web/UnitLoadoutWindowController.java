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

import de.greluc.krt.profit.basetool.frontend.kernel.web.FragmentController;
import de.greluc.krt.profit.basetool.frontend.loadout.client.UnitLoadoutBackendClient;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Renders the lines and the window of the active loadouts in the unit overview (REQ-LOADOUT-033).
 * The backend decides which ships the reader reaches.
 */
@Controller
@FragmentController("/hangar/squadron/loadouts")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class UnitLoadoutWindowController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final UnitLoadoutBackendClient loadouts;
  private final ValuePanel valuePanel;
  private final CircleLoadoutWindow window;

  /**
   * Renders the lines of the ships of one type.
   *
   * @param shipTypeId the ship type
   * @param locale the page's language
   * @param model receives {@code lines}
   * @return the lines
   */
  @GetMapping(headers = AJAX)
  public @NotNull String showUnitLoadoutLines(
      @RequestParam(name = "type") @NotNull UUID shipTypeId,
      @NotNull Locale locale,
      @NotNull Model model) {
    model.addAttribute("lines", valuePanel.shipLines(loadouts.ofType(shipTypeId), locale));
    return "loadout/fragments/lines :: unit";
  }

  /**
   * Renders the active loadout of one ship.
   *
   * @param shipId the ship
   * @param locale the page's language
   * @param model receives what {@link CircleLoadoutWindow} fills
   * @return the content of the window
   */
  @GetMapping(path = "/{shipId}", headers = AJAX)
  public @NotNull String showUnitLoadout(
      @PathVariable @NotNull UUID shipId, @NotNull Locale locale, @NotNull Model model) {
    return window.render(model, () -> loadouts.read(shipId), locale);
  }
}
