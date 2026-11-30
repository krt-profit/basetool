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
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixWaitingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairsDto;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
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
   * Renders the tab „Revisionen", or only its content for a fragment swap (REQ-FE-002); the
   * banner's waiting revision comes from the overview's pending one.
   *
   * @param fragment {@code "revisions"} to render only the tab's content
   * @param model Thymeleaf model
   * @return the page view, or its {@code revisions} fragment
   */
  @NotNull
  @GetMapping(PATH)
  public String page(@RequestParam(required = false) @Nullable String fragment, Model model) {
    Tab<LoanerMatrixOverviewDto> tab =
        new Tab<>(
            REVISIONS_FRAGMENT,
            "overview",
            loanerMatrixClient::overview,
            LoanerMatrixOverviewDto.EMPTY,
            overview -> {
              LoanerMatrixPendingDto pending = overview == null ? null : overview.pending();
              return pending == null ? null : pending.waiting();
            });
    return fill(tab, fragment, model)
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
    Tab<LoanerPairsDto> tab =
        new Tab<>(
            PAIRS_FRAGMENT,
            "pairs",
            loanerMatrixClient::pairs,
            LoanerPairsDto.EMPTY,
            _ -> readWaiting());
    return fill(tab, fragment, model)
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
    Tab<LoanerMatrixTextsDto> tab =
        new Tab<>(
            TEXTS_FRAGMENT,
            "texts",
            loanerMatrixClient::texts,
            LoanerMatrixTextsDto.EMPTY,
            _ -> readWaiting());
    return fill(tab, fragment, model)
        ? "catalogue/admin/loaner-matrix :: texts"
        : "catalogue/admin/loaner-matrix";
  }

  /**
   * Reads the tab's content and the banner's waiting revision into the model: the content under the
   * tab's attribute, its empty stand-in after a failed read, and whether it could be read under the
   * attribute with {@code Available} appended.
   *
   * @param tab the tab
   * @param fragment the requested fragment; the tab's own renders only the tab's content
   * @param model Thymeleaf model
   * @param <T> the tab's content
   * @return whether only the tab's content renders
   */
  private <T> boolean fill(@NotNull Tab<T> tab, @Nullable String fragment, @NotNull Model model) {
    T content = SectionFallback.load(log, "loaner-" + tab.fragment(), tab.read(), null);
    model.addAttribute("tab", tab.fragment());
    model.addAttribute(tab.attribute() + "Available", content != null);
    model.addAttribute(tab.attribute(), Objects.requireNonNullElse(content, tab.empty()));
    model.addAttribute(WAITING, tab.waiting().apply(content));
    return tab.fragment().equals(fragment);
  }

  /**
   * Reads the revision that waits, for the banner of a tab whose content does not carry it.
   *
   * @return the waiting revision, or {@code null} when none waits or it could not be read
   */
  private @Nullable LoanerMatrixWaitingDto readWaiting() {
    return SectionFallback.load(log, "loaner-waiting", loanerMatrixClient::waiting, null);
  }

  /**
   * One tab of the page.
   *
   * @param fragment the tab's live-synced section, also its fragment's name
   * @param attribute the model attribute of the tab's content
   * @param read reads the tab's content
   * @param empty what the tab shows after a failed read
   * @param waiting finds the banner's waiting revision, given the content or {@code null}
   * @param <T> the tab's content
   */
  private record Tab<T>(
      @NotNull String fragment,
      @NotNull String attribute,
      @NotNull Supplier<T> read,
      @NotNull T empty,
      @NotNull Function<T, LoanerMatrixWaitingDto> waiting) {}
}
