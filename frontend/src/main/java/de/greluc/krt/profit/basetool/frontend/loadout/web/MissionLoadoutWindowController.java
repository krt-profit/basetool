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
import de.greluc.krt.profit.basetool.frontend.loadout.client.MissionLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.KeyValueColumn;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionLoadoutRow;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionShipLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipKeyValuesDto;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Renders the loadouts of a mission's ships for its crew board, its tab and the window
 * (REQ-MISSION-039). The backend decides who belongs to the mission's circle.
 */
@Controller
@FragmentController("/missions/{missionId}/loadouts")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class MissionLoadoutWindowController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final MissionLoadoutBackendClient loadouts;
  private final ValuePanel valuePanel;
  private final CircleLoadoutWindow window;

  /**
   * Renders the table of the ships and the line of each unit.
   *
   * @param missionId the mission
   * @param locale the page's language
   * @param model receives {@code missionId}, {@code rows} and {@code columns}
   * @return the parts the page's script puts into their places
   */
  @GetMapping(headers = AJAX)
  public @NotNull String showMissionLoadouts(
      @PathVariable @NotNull UUID missionId, @NotNull Locale locale, @NotNull Model model) {
    model.addAttribute("missionId", missionId);
    model.addAttribute("columns", KeyValueColumn.values());
    model.addAttribute(
        "rows", loadouts.of(missionId).stream().map(ship -> row(ship, locale)).toList());
    return "loadout/fragments/mission-loadouts :: ships";
  }

  /**
   * Renders the loadout a unit's ship flies with.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @param locale the page's language
   * @param model receives what {@link CircleLoadoutWindow} fills
   * @return the content of the window
   */
  @GetMapping(path = "/units/{unitId}", headers = AJAX)
  public @NotNull String showMissionLoadout(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID unitId,
      @NotNull Locale locale,
      @NotNull Model model) {
    return window.render(model, () -> loadouts.read(missionId, unitId), locale);
  }

  private @NotNull MissionLoadoutRow row(
      @NotNull MissionShipLoadoutDto ship, @NotNull Locale locale) {
    ShipKeyValuesDto line = ship.line();
    return new MissionLoadoutRow(
        ship.unitId(),
        ship.unitName(),
        ship.shipTypeName(),
        line == null ? null : valuePanel.shipLines(List.of(line), locale).getFirst(),
        ship.own());
  }
}
