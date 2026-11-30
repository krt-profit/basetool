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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.LoanerMatrixBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixPendingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairsDto;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Admin-only page „Loaner-Matrix" in the master data: the tab „Revisionen" with the reads, the kept
 * revisions, the waiting revision and the revision in force, the tab „Texte" with every text, and
 * the tab „Paare" with every granting type and its pairs; each carries the banner „Loaner-Matrix
 * wartet" while a revision waits (REQ-HANGAR-026, REQ-HANGAR-029, REQ-HANGAR-033, REQ-HANGAR-040).
 * Its JSON writes and reads are {@link AdminLoanerMatrixRelayController}'s.
 */
@Controller
@UsesLayoutModel
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class AdminLoanerMatrixPageController {

  /** The page's path, which shows the tab „Revisionen". */
  static final String PATH = "/admin/loaner-matrix";

  /** The tab „Texte". */
  static final String TEXTS_PATH = PATH + "/texts";

  /** The live-synced section of the tab „Revisionen". */
  static final String REVISIONS_FRAGMENT = "revisions";

  /** The live-synced section of the tab „Texte". */
  static final String TEXTS_FRAGMENT = "texts";

  /** The tab „Paare". */
  static final String PAIRS_PATH = PATH + "/pairs";

  /** The live-synced section of the tab „Paare". */
  static final String PAIRS_FRAGMENT = "pairs";

  /** The model attribute of the banner „Loaner-Matrix wartet", absent while no revision waits. */
  static final String WAITING = "loanerWaiting";

  /** Reads the matrix. */
  private final LoanerMatrixBackendClient loanerMatrixClient;

  /**
   * Renders the tab „Revisionen", or only its content for a fragment swap (REQ-FE-002).
   *
   * @param fragment {@code "revisions"} to render only the tab's content
   * @param model Thymeleaf model
   * @return the page view, or its {@code revisions} fragment
   */
  @NotNull
  @GetMapping(PATH)
  public String page(@RequestParam(required = false) @Nullable String fragment, Model model) {
    LoanerMatrixOverviewDto overview =
        SectionFallback.load(log, "loaner-revisions", loanerMatrixClient::overview, null);
    model.addAttribute("tab", REVISIONS_FRAGMENT);
    model.addAttribute("overviewAvailable", overview != null);
    model.addAttribute(
        "overview", Objects.requireNonNullElse(overview, LoanerMatrixOverviewDto.EMPTY));
    LoanerMatrixPendingDto pending = overview == null ? null : overview.pending();
    model.addAttribute(WAITING, pending == null ? null : pending.waiting());
    return REVISIONS_FRAGMENT.equals(fragment)
        ? "catalogue/admin/loaner-matrix :: revisions"
        : "catalogue/admin/loaner-matrix";
  }

  /**
   * Renders the tab „Paare", or only its content for a fragment swap (REQ-FE-002).
   *
   * @param fragment {@code "pairs"} to render only the tab's content
   * @param model Thymeleaf model
   * @return the page view, or its {@code pairs} fragment
   */
  @NotNull
  @GetMapping(PAIRS_PATH)
  public String pairs(@RequestParam(required = false) @Nullable String fragment, Model model) {
    LoanerPairsDto pairs =
        SectionFallback.load(log, "loaner-pairs", loanerMatrixClient::pairs, null);
    model.addAttribute("tab", PAIRS_FRAGMENT);
    model.addAttribute("pairsAvailable", pairs != null);
    model.addAttribute("pairs", Objects.requireNonNullElse(pairs, LoanerPairsDto.EMPTY));
    model.addAttribute(
        WAITING, SectionFallback.load(log, "loaner-waiting", loanerMatrixClient::waiting, null));
    return PAIRS_FRAGMENT.equals(fragment)
        ? "catalogue/admin/loaner-matrix :: pairs"
        : "catalogue/admin/loaner-matrix";
  }

  /**
   * Renders the tab „Texte", or only its content for a fragment swap (REQ-FE-002).
   *
   * @param fragment {@code "texts"} to render only the tab's content
   * @param model Thymeleaf model
   * @return the page view, or its {@code texts} fragment
   */
  @NotNull
  @GetMapping(TEXTS_PATH)
  public String texts(@RequestParam(required = false) @Nullable String fragment, Model model) {
    LoanerMatrixTextsDto texts =
        SectionFallback.load(log, "loaner-texts", loanerMatrixClient::texts, null);
    model.addAttribute("tab", TEXTS_FRAGMENT);
    model.addAttribute("textsAvailable", texts != null);
    model.addAttribute("texts", Objects.requireNonNullElse(texts, LoanerMatrixTextsDto.EMPTY));
    model.addAttribute(
        WAITING, SectionFallback.load(log, "loaner-waiting", loanerMatrixClient::waiting, null));
    return TEXTS_FRAGMENT.equals(fragment)
        ? "catalogue/admin/loaner-matrix :: texts"
        : "catalogue/admin/loaner-matrix";
  }
}
