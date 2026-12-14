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

import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.reputation.client.ReputationBackendClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The admin's member tab „Ruf" ({@code /admin/members/{userId}/reputation}): the member's standings
 * with the same list and pickers as „Mein Ruf" (REQ-REP-003, REQ-REP-006). The writes go through
 * {@link AdminMemberReputationRelayController}.
 */
@Controller
@UsesLayoutModel
@RequestMapping(AdminMemberReputationPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class AdminMemberReputationPageController {

  /** The page's path, also the base of its relay endpoints. */
  static final String PAGE = "/admin/members/{userId}/reputation";

  /** Reads the member's standings and the member. */
  private final ReputationBackendClient reputationClient;

  /**
   * Renders the tab, or with {@code fragment=results} only the list. A failed read renders an empty
   * list with {@code error} set.
   *
   * @param userId the member
   * @param search a fragment of a faction's or scope's name; blank for none
   * @param state {@code RECORDED} or {@code OPEN} to keep only those rows; anything else keeps all
   * @param fragment {@code results} for the list fragment; anything else renders the page
   * @param locale the page locale
   * @param model receives the list, the filter values, the member's live-sync room and the write
   *     base, {@code error} on a failed read, and for the page {@code memberId} and {@code
   *     memberName}
   * @return {@code reputation/admin/member-reputation}, or the list fragment
   */
  @NotNull
  @GetMapping
  public String page(
      @PathVariable @NotNull UUID userId,
      @Nullable @RequestParam(required = false) String search,
      @Nullable @RequestParam(required = false) String state,
      @Nullable @RequestParam(required = false) String fragment,
      @Nullable Locale locale,
      Model model) {
    MemberReputationResponse response =
        SectionFallback.load(
            log, "reputation-member", () -> reputationClient.memberReputation(userId), null);
    ReputationListModel.fill(model, response, search, state, locale);
    String listUrl = "/admin/members/" + userId + "/reputation";
    model.addAttribute(
        "reputationLiveSyncTopic", LiveSyncTopicClass.REPUTATION_OWN.topic(userId.toString()));
    model.addAttribute("reputationListUrl", listUrl);
    if (ReputationListModel.RESULTS_FRAGMENT.equals(fragment)) {
      return ReputationListModel.RESULTS_VIEW;
    }
    model.addAttribute("memberId", userId);
    model.addAttribute("memberName", memberName(userId));
    return "reputation/admin/member-reputation";
  }

  /**
   * Reads the name the page head shows for the member.
   *
   * @param userId the member
   * @return the effective name, else the username; {@code null} when the member cannot be read
   */
  private @Nullable String memberName(@NotNull UUID userId) {
    UserDto member =
        SectionFallback.load(
            log, "reputation-member-name", () -> reputationClient.member(userId), null);
    if (member == null) {
      return null;
    }
    return member.effectiveName() != null ? member.effectiveName() : member.username();
  }
}
