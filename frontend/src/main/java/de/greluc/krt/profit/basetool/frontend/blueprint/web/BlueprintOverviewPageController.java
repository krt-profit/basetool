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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintOutputCategory;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintOverviewEntryDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintOverviewOwnerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.web.CatalogueCorrectionMarkers;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ListAddress;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.technical.PrefixPreservingStringEditor;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Page controller for the org-unit blueprint availability overview and its lazy owner drill-down.
 * The backend enforces access; a non-eligible caller gets an empty page.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/blueprint-overview")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class BlueprintOverviewPageController {

  /** Selectable page sizes (REQ-INV-013); requests with any other size fall back to the default. */
  private static final List<Integer> PAGE_SIZES = List.of(10, 50, 100);

  /** Page size applied when the request carries none (or a non-whitelisted one). */
  private static final int DEFAULT_PAGE_SIZE = 50;

  /** The leading space distinguishes a magazine key from an ordinary name (REQ-INV-012). */
  private static final String MAGAZINE_KEY_PREFIX = " mag:";

  /** Reads the availability overview and its owners. */
  private final BlueprintBackendClient blueprintClient;

  /** Reads the applied corrections for the displayed products. */
  private final CatalogueCorrectionMarkers markers;

  @InitBinder("productKey")
  static void bindProductKey(@NotNull WebDataBinder binder) {
    binder.registerCustomEditor(
        String.class, new PrefixPreservingStringEditor(MAGAZINE_KEY_PREFIX));
  }

  /**
   * Renders one page of the blueprint availability list. {@code size} is limited to {@link
   * #PAGE_SIZES}; {@code search} is filtered by the backend before pagination. A backend failure
   * yields an empty list plus an error banner.
   *
   * @param page zero-based page index, defaulted/clamped to 0
   * @param size requested page size; only {@link #PAGE_SIZES} are honoured
   * @param search optional case-insensitive product-name fragment
   * @param category optional category of the crafted item
   * @param fragment {@code "results"} renders only the table + pagination fragment (REQ-FE-002)
   * @param model model populated with the page content, {@code overviewPage}, {@code search} and
   *     {@code pageSizes}
   * @return the {@code blueprint-overview} view name, or its {@code results} fragment
   */
  @NotNull
  @GetMapping
  public String view(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) BlueprintOutputCategory category,
      @RequestParam(required = false) String fragment,
      Model model) {
    int effectivePage = page == null || page < 0 ? 0 : page;
    int effectiveSize = size != null && PAGE_SIZES.contains(size) ? size : DEFAULT_PAGE_SIZE;
    String trimmedSearch = search == null || search.isBlank() ? null : search.trim();
    if (!SectionFallback.run(
        log,
        "blueprint-overview",
        () -> addOverviewPage(effectivePage, effectiveSize, trimmedSearch, category, model))) {
      model.addAttribute("error", "error.blueprintOverview.load");
      model.addAttribute("overview", new ArrayList<BlueprintOverviewEntryDto>());
      model.addAttribute("overviewPage", null);
    }
    model.addAttribute("search", trimmedSearch);
    model.addAttribute("category", category);
    model.addAttribute("categories", BlueprintOutputCategory.values());
    model.addAttribute(
        "overviewBase",
        ListAddress.of("/blueprint-overview")
            .with("search", trimmedSearch)
            .with("category", category)
            .toString());
    model.addAttribute("pageSizes", PAGE_SIZES);
    model.addAttribute("pageSize", effectiveSize);
    return "results".equals(fragment)
        ? "blueprint/blueprint-overview :: results"
        : "blueprint/blueprint-overview";
  }

  /**
   * Relays the lazy owner drill-down for one product as JSON.
   *
   * @param productKey the normalized product key whose owners to list
   * @return the owning in-scope members, or an empty list on any backend failure
   */
  @GetMapping("/owners")
  @ResponseBody
  public List<BlueprintOverviewOwnerDto> owners(@RequestParam String productKey) {
    List<BlueprintOverviewOwnerDto> owners =
        SectionFallback.load(
            log,
            "blueprint-overview-owners",
            () -> blueprintClient.overviewOwners(productKey),
            null);
    return owners != null ? owners : List.of();
  }

  /**
   * Loads one page of the availability overview and adds its rows and the page envelope.
   *
   * @param page zero-based, already-clamped page index
   * @param size the whitelisted page size
   * @param search the trimmed product-name fragment, or {@code null} for no filter
   * @param category optional category of the crafted item
   * @param model the model receiving {@code overview} and {@code overviewPage}
   */
  private void addOverviewPage(
      int page,
      int size,
      @Nullable String search,
      @Nullable BlueprintOutputCategory category,
      @NotNull Model model) {
    PageResponse<BlueprintOverviewEntryDto> res =
        blueprintClient.overviewPage(page, size, search, category);
    List<BlueprintOverviewEntryDto> overview =
        res != null && res.content() != null ? new ArrayList<>(res.content()) : new ArrayList<>();
    model.addAttribute("overview", overview);
    model.addAttribute(
        "correctionMarkers",
        markers.products(overview.stream().map(BlueprintOverviewEntryDto::productKey).toList()));
    model.addAttribute("overviewPage", res);
  }
}
