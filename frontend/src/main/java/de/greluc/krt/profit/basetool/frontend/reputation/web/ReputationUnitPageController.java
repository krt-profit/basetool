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

package de.greluc.krt.profit.basetool.frontend.reputation.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.reputation.client.ReputationBackendClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitFilter;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitList;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationUnitOverviewResponse;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The tab „Org-Einheit" of the reputation page ({@code /reputation/unit}): who in the caller's org
 * units holds which standing, filtered by faction, scope and minimum standing (REQ-REP-007). It
 * reads only; the backend narrows it to the caller's reach.
 */
@Controller
@UsesLayoutModel
@RequestMapping(ReputationUnitPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class ReputationUnitPageController {

  /** The tab's path. */
  static final String PAGE = "/reputation/unit";

  /** The view of the overview's list fragment, for the in-place swap. */
  static final String RESULTS_VIEW = "reputation/fragments/unit-standings :: results";

  /** The message key the tab shows when the overview could not be read. */
  static final String LOAD_ERROR = "reputation.unit.error.load";

  /** Reads the unit overview. */
  private final ReputationBackendClient reputationClient;

  /**
   * Renders the tab, or with {@code fragment=results} only the list. A failed read renders an empty
   * list with {@code error} set.
   *
   * @param search a fragment of a faction's, scope's, standing's or holder's name; blank for none
   * @param faction the id of the faction to keep; blank for every faction
   * @param scope the id of the scope to keep; blank for every scope
   * @param min the id of the lowest standing to keep on the scope's ladder; read only with a scope
   * @param fragment {@code results} for the list fragment; anything else renders the page
   * @param locale the page locale
   * @param model receives the list, the filter values, the chosen scope's ladder, the live-sync
   *     room and {@code error} on a failed read
   * @return {@code reputation/unit}, or the list fragment
   */
  @NotNull
  @GetMapping
  public String page(
      @Nullable @RequestParam(required = false) String search,
      @Nullable @RequestParam(required = false) String faction,
      @Nullable @RequestParam(required = false) String scope,
      @Nullable @RequestParam(required = false) String min,
      @Nullable @RequestParam(required = false) String fragment,
      @Nullable Locale locale,
      Model model) {
    ReputationUnitOverviewResponse response =
        SectionFallback.load(log, "reputation-units", reputationClient::unitOverview, null);
    ReputationUnitFilter filter = ReputationUnitFilter.parse(search, faction, scope, min);
    if (response == null) {
      model.addAttribute("error", LOAD_ERROR);
    }
    ReputationUnitList list =
        response == null
            ? ReputationUnitList.EMPTY
            : ReputationUnitList.of(response, filter, locale);
    model.addAttribute("unitReputation", list);
    model.addAttribute("search", filter.search());
    model.addAttribute("factionFilter", text(filter.factionId()));
    model.addAttribute("scopeFilter", text(filter.scopeId()));
    model.addAttribute("minFilter", text(filter.minStandingId()));
    model.addAttribute("minLadder", list.ladderOf(filter.scopeId()));
    model.addAttribute("unitReputationLiveSyncTopic", LiveSyncTopicClass.REPUTATION_UNITS.prefix());
    model.addAttribute("unitReputationListUrl", PAGE);
    return ReputationListModel.RESULTS_FRAGMENT.equals(fragment) ? RESULTS_VIEW : "reputation/unit";
  }

  /**
   * Echoes a filter id into its control.
   *
   * @param id the id, or {@code null}
   * @return the id's text, or the empty string for none
   */
  private static @NotNull String text(@Nullable UUID id) {
    return id == null ? "" : id.toString();
  }
}
