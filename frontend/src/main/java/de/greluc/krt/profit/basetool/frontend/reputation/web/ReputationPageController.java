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
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.reputation.client.ReputationBackendClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The member's page „Mein Ruf" ({@code /reputation}): one row per scope of every faction the member
 * may rank, each with a standing picker that saves at once (REQ-REP-006). The writes go through
 * {@link ReputationRelayController}, after which the list re-renders in place.
 */
@Controller
@UsesLayoutModel
@RequestMapping(ReputationPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class ReputationPageController {

  /** The page's path, also the base of its relay endpoints. */
  static final String PAGE = "/reputation";

  /** Reads the caller's standings. */
  private final ReputationBackendClient reputationClient;

  /**
   * Renders the page, or with {@code fragment=results} only the list. A failed read renders an
   * empty list with {@code error} set.
   *
   * @param search a fragment of a faction's or scope's name; blank for none
   * @param state {@code RECORDED} or {@code OPEN} to keep only those rows; anything else keeps all
   * @param fragment {@code results} for the list fragment; anything else renders the page
   * @param principal the signed-in member
   * @param locale the page locale
   * @param model receives the list, the filter values, the member's live-sync room and the write
   *     base, and {@code error} on a failed read
   * @return {@code reputation/reputation}, or the list fragment
   */
  @NotNull
  @GetMapping
  public String page(
      @Nullable @RequestParam(required = false) String search,
      @Nullable @RequestParam(required = false) String state,
      @Nullable @RequestParam(required = false) String fragment,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @Nullable Locale locale,
      Model model) {
    MemberReputationResponse response =
        SectionFallback.load(log, "reputation-own", reputationClient::ownReputation, null);
    ReputationListModel.fill(model, response, search, state, locale);
    String memberId = CurrentUser.userIdText(principal);
    model.addAttribute(
        "reputationLiveSyncTopic",
        memberId == null ? null : LiveSyncTopicClass.REPUTATION_OWN.topic(memberId));
    model.addAttribute("reputationListUrl", PAGE);
    return ReputationListModel.RESULTS_FRAGMENT.equals(fragment)
        ? ReputationListModel.RESULTS_VIEW
        : "reputation/reputation";
  }
}
