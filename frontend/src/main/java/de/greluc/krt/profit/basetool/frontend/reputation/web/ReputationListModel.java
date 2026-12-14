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

import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationList;
import de.greluc.krt.profit.basetool.frontend.reputation.model.ReputationStateFilter;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.ui.Model;

/**
 * Fills the model the shared standings list of „Mein Ruf" and the admin's member tab renders from
 * (REQ-REP-006).
 */
final class ReputationListModel {

  /** The {@code fragment} value that renders only the list, for the in-place swap. */
  static final String RESULTS_FRAGMENT = "results";

  /** The view of the list fragment. */
  static final String RESULTS_VIEW = "reputation/fragments/standings :: " + RESULTS_FRAGMENT;

  /** The message key the list shows when the standings could not be read. */
  static final String LOAD_ERROR = "reputation.error.load";

  /** Not instantiable: a holder of static helpers. */
  private ReputationListModel() {
    throw new AssertionError("no instances");
  }

  /**
   * Adds the list, the filter values and, on a failed read, {@code error}.
   *
   * @param model the page or fragment model
   * @param response the member's standings, or {@code null} when they could not be read
   * @param search the search box's value, or {@code null}
   * @param state the segment's query value, or {@code null}
   * @param locale the page locale the names are shown in
   */
  static void fill(
      @NotNull Model model,
      @Nullable MemberReputationResponse response,
      @Nullable String search,
      @Nullable String state,
      @Nullable Locale locale) {
    ReputationStateFilter segment = ReputationStateFilter.parse(state);
    String searched = search == null ? "" : search.strip();
    if (response == null) {
      model.addAttribute("error", LOAD_ERROR);
    }
    model.addAttribute(
        "reputation",
        response == null
            ? ReputationList.EMPTY
            : ReputationList.of(response, searched, segment, locale));
    model.addAttribute("search", searched);
    model.addAttribute("state", segment == null ? "" : segment.name());
  }
}
