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

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The loadout page of one of the caller's ships (REQ-LOADOUT-027): the switcher, the slot table and
 * the calculator's values. The writes go through {@link ShipLoadoutRelayController}, after which
 * the page renders in place.
 */
@Controller
@UsesLayoutModel
@RequestMapping(ShipLoadoutPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ShipLoadoutPageController {

  /** The page's path, also the base of its relay endpoints. */
  static final String PAGE = "/hangar/ships/{shipId}/loadouts";

  /** The {@code fragment} value that renders only the editor, for the in-place swap. */
  static final String EDITOR_FRAGMENT = "editor";

  private final LoadoutBackendClient loadouts;
  private final ShipLoadoutPage page;

  /**
   * Renders the page, or with {@code fragment=editor} only the editor.
   *
   * @param shipId the ship; another member's one is answered like an unknown one
   * @param loadout the loadout to show; the default loadout without one or for one that is gone
   * @param fragment {@code editor} for the editor alone; anything else renders the page
   * @param principal the signed-in member
   * @param locale the page's language
   * @param model receives what {@link ShipLoadoutPage} fills, the page's address and the member's
   *     live-sync room
   * @return {@code loadout/ship-loadouts}, or its editor fragment
   */
  @GetMapping
  public @NotNull String page(
      @PathVariable @NotNull UUID shipId,
      @Nullable @RequestParam(required = false) UUID loadout,
      @Nullable @RequestParam(required = false) String fragment,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @NotNull Locale locale,
      @NotNull Model model) {
    ShipLoadoutsDto ship = loadouts.ofShip(shipId);
    if (ship == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    page.fill(model, ship, loadout, locale);
    String memberId = CurrentUser.userIdText(principal);
    model.addAttribute(
        "loadoutLiveSyncTopic",
        memberId == null ? null : LiveSyncTopicClass.LOADOUTS_OWN.topic(memberId));
    model.addAttribute("loadoutPageUrl", PAGE.replace("{shipId}", shipId.toString()));
    return EDITOR_FRAGMENT.equals(fragment)
        ? "loadout/fragments/editor :: " + EDITOR_FRAGMENT
        : "loadout/ship-loadouts";
  }
}
