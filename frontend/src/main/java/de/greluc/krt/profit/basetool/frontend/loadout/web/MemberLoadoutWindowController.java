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
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.FragmentController;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.MemberLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.InspectedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberShipLoadoutsDto;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** Renders the window that shows an administrator a member's loadouts (REQ-LOADOUT-036). */
@Controller
@FragmentController("/admin/members/{memberId}/hangar/ships/{shipId}/loadouts")
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class MemberLoadoutWindowController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final MemberLoadoutBackendClient loadouts;
  private final LoadoutReadings readings;

  /**
   * Renders one loadout of the ship with the choice of all of them.
   *
   * @param memberId the member
   * @param shipId the ship
   * @param loadoutId the loadout, or {@code null} for the active one, else the oldest one
   * @param locale the page's language
   * @param model receives {@code memberId}, {@code ship} and {@code inspected}, and what {@link
   *     LoadoutReadings} fills; {@code inspected} is absent when the loadout is gone
   * @return the content of the window
   */
  @GetMapping(headers = AJAX)
  public @NotNull String showMemberLoadout(
      @PathVariable @NotNull UUID memberId,
      @PathVariable @NotNull UUID shipId,
      @RequestParam(name = "loadout", required = false) UUID loadoutId,
      @NotNull Locale locale,
      @NotNull Model model) {
    try {
      MemberShipLoadoutsDto ship = loadouts.ofShip(memberId, shipId);
      InspectedLoadoutDto inspected = ship == null ? null : read(memberId, ship, loadoutId);
      if (inspected != null) {
        model.addAttribute("memberId", memberId);
        model.addAttribute("ship", ship);
        model.addAttribute("inspected", inspected);
        readings.fill(model, inspected, locale);
      }
    } catch (BackendServiceException refused) {
      SectionFallback.rethrowHandOff(refused);
      if (refused.getStatusCode() != HttpStatus.NOT_FOUND.value()) {
        throw refused;
      }
    }
    return "loadout/fragments/member-loadouts :: window";
  }

  private @Nullable InspectedLoadoutDto read(
      @NotNull UUID memberId, @NotNull MemberShipLoadoutsDto ship, @Nullable UUID loadoutId) {
    UUID shown = loadoutId == null ? ship.first() : loadoutId;
    boolean listed = ship.loadouts().stream().anyMatch(loadout -> loadout.id().equals(shown));
    return shown == null || !listed ? null : loadouts.read(memberId, shown);
  }
}
