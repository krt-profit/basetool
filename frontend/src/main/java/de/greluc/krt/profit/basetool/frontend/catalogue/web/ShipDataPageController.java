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

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueListBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.LoanerMatrixBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.ShipTypeLoanerBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerForm;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipDataLoaners;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeForm;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogPages;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogPages.CompleteCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Spring MVC controller for the ship-data admin page ({@code /ship-data}): the manufacturer and
 * ship-type catalogs including hidden entries with the column „Loaner", visibility toggles, and a
 * squadron-wide reset of every ship's {@code fitted} flag; the concept-ship override is {@link
 * ShipTypeConceptOverrideRelayController}.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/ship-data")
@RequiredArgsConstructor
@Slf4j
public class ShipDataPageController {

  /** The page path, also the base of the pagination links. */
  private static final String PATH = "/ship-data";

  /** The fragment value of the administrators' banner „Loaner-Matrix wartet" alone. */
  private static final String LOANER_BANNER_FRAGMENT = "loaner-banner";

  /** The fragment value of the manufacturer table alone. */
  private static final String MANUFACTURERS_FRAGMENT = "manufacturers";

  /** The section name of the page's catalogue reads in the fallback log line. */
  private static final String SECTION = "ship-data";

  /** The model attribute of the error key a failed catalogue read sets. */
  private static final String ERROR_ATTRIBUTE = "error";

  /** The error key a failed catalogue read sets. */
  private static final String LOAD_ERROR = "error.shipdata.load";

  /** The model attribute of the column „Loaner". */
  private static final String LOANERS = "loaners";

  /** Reads and writes the manufacturer and ship-type catalogues. */
  private final CatalogueBackendClient catalogueClient;

  /** Reads the displayed page of the paginated catalogue list. */
  private final CatalogueListBackendClient listClient;

  /** Reads the waiting loaner matrix revision for the administrators' banner. */
  private final LoanerMatrixBackendClient loanerMatrixClient;

  /** Reads the loaner pairs of the column „Loaner", shaped by the viewer's role. */
  private final ShipTypeLoanerBackendClient loanerClient;

  /** Tells whether the viewer is an administrator, who alone sees the banner. */
  private final FrontendAuthHelperService authHelper;

  /**
   * Renders one page of the ship types, narrowed by a server-side name search, and the complete
   * manufacturer catalogue, both including hidden entries (REQ-ADMIN-001), and seeds empty forms.
   *
   * <p>A backend failure sets an error key; a page walk that hits its safety cap sets {@code
   * catalogTruncated} so the template warns (REQ-ADMIN-002). The results fragment loads the ship
   * type page only, the manufacturers fragment the manufacturers only.
   *
   * @param query ship-type name fragment to search for, may be {@code null}
   * @param page zero-based ship-type page index, may be {@code null}
   * @param size ship-type page size out of 25, 50 and 100, may be {@code null}
   * @param fragment {@code results} to render only the swapped ship-type list fragment, {@code
   *     manufacturers} only the manufacturer table, {@code loaner-banner} only the administrators'
   *     banner
   * @param model Thymeleaf model populated with both forms, both lists and the optional error key
   * @return the {@code ship-data} view, or its ship-type results, manufacturer or banner fragment
   */
  @NotNull
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  @SuppressWarnings("unchecked")
  public String listData(
      @RequestParam(required = false) String query,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String fragment,
      Model model) {
    CatalogueListPaging paging = CatalogueListPaging.of(page, size, query);
    paging.addTo(model, "shipTypes", paging.orEmpty(null), PATH);
    model.addAttribute("shipTypes", List.of());
    if (LOANER_BANNER_FRAGMENT.equals(fragment)) {
      addLoanerBanner(model);
      return "catalogue/ship-data :: loanerBanner";
    }
    if (CatalogueListPaging.wantsResults(fragment)) {
      if (!SectionFallback.run(log, SECTION, () -> addShipTypePage(model, paging))) {
        model.addAttribute(ERROR_ATTRIBUTE, LOAD_ERROR);
      }
      return "catalogue/ship-data :: shipTypesResults";
    }
    if (MANUFACTURERS_FRAGMENT.equals(fragment)) {
      if (!SectionFallback.run(log, SECTION, () -> addManufacturers(model))) {
        model.addAttribute(ERROR_ATTRIBUTE, LOAD_ERROR);
      }
      return "catalogue/ship-data :: manufacturersResults";
    }
    addLoanerBanner(model);

    if (!model.containsAttribute("manufacturerForm")) {
      model.addAttribute("manufacturerForm", new ManufacturerForm("", "", "", "", ""));
    }
    if (!model.containsAttribute("shipTypeForm")) {
      model.addAttribute("shipTypeForm", new ShipTypeForm("", null, ""));
    }

    if (!SectionFallback.run(log, SECTION, () -> addCatalogs(model, paging))) {
      model.addAttribute(ERROR_ATTRIBUTE, LOAD_ERROR);
    }

    return "catalogue/ship-data";
  }

  /**
   * Adds the waiting loaner matrix revision for an administrator's banner (REQ-HANGAR-033); a
   * member sees no banner, and an unreachable backend shows none.
   *
   * @param model the ship-data model
   */
  private void addLoanerBanner(@NotNull Model model) {
    model.addAttribute(
        AdminLoanerMatrixPageController.WAITING,
        authHelper.isAdmin()
            ? SectionFallback.load(log, "loaner-waiting", loanerMatrixClient::waiting, null)
            : null);
  }

  /**
   * Adds the displayed ship-type page and its column „Loaner" from one read of the pairs
   * (REQ-ADMIN-001); a failed pair read leaves the column unavailable, which the list warns about
   * (REQ-ADMIN-002).
   *
   * @param model the ship-data model
   * @param paging the requested page, size and search
   */
  private void addShipTypePage(@NotNull Model model, @NotNull CatalogueListPaging paging) {
    PageResponse<ShipTypeDto> shipTypesPage =
        paging.orEmpty(listClient.shipTypes(paging.query(), paging.page(), paging.size()));
    paging.addTo(model, "shipTypes", shipTypesPage, PATH);
    model.addAttribute("shipTypes", shipTypesPage.content());
    model.addAttribute(
        LOANERS,
        SectionFallback.load(
            log,
            "ship-data-loaners",
            () -> ShipDataLoaners.of(loanerClient.pairs()),
            ShipDataLoaners.UNAVAILABLE));
  }

  /**
   * Adds the displayed ship-type page, every ship-type name for the search suggestions, the
   * name-sorted manufacturers and whether either page walk hit its cap.
   *
   * @param model the ship-data model
   * @param paging the requested page, size and search
   */
  private void addCatalogs(@NotNull Model model, @NotNull CatalogueListPaging paging) {
    addShipTypePage(model, paging);
    boolean manufacturersTruncated = addManufacturers(model);

    CompleteCatalog<ShipTypeDto> shipTypesCatalog =
        CatalogPages.fetchAll(catalogueClient::shipTypePage);
    model.addAttribute(
        "shipTypeNames",
        shipTypesCatalog.items().stream()
            .map(ShipTypeDto::name)
            .filter(Objects::nonNull)
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .toList());

    model.addAttribute("catalogTruncated", manufacturersTruncated || shipTypesCatalog.truncated());
  }

  /**
   * Adds every manufacturer, hidden ones included, sorted by name (REQ-ADMIN-001).
   *
   * @param model the ship-data model
   * @return {@code true} when the page walk hit its safety cap, so the list is incomplete
   */
  private boolean addManufacturers(@NotNull Model model) {
    CompleteCatalog<ManufacturerDto> catalog =
        CatalogPages.fetchAll(catalogueClient::manufacturerPage);
    List<ManufacturerDto> manufacturers = new ArrayList<>(catalog.items());
    manufacturers.sort(Comparator.comparing(ManufacturerDto::name, String.CASE_INSENSITIVE_ORDER));
    model.addAttribute("manufacturers", manufacturers);
    return catalog.truncated();
  }

  /**
   * Toggles a manufacturer's hidden flag; a failure redirects with an error query parameter.
   *
   * @param id manufacturer id
   * @param hidden desired new flag value
   * @param redirectAttributes flash attributes carrier
   * @return redirect to {@code /ship-data} (optionally with {@code ?error=...})
   */
  @NotNull
  @PostMapping("/manufacturers/{id}/visibility")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  public String toggleManufacturerVisibility(
      @PathVariable @NotNull UUID id,
      @RequestParam boolean hidden,
      RedirectAttributes redirectAttributes) {
    try {
      catalogueClient.setManufacturerHidden(id, hidden);
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Update Manufacturer visibility failed", e);
      return "redirect:/ship-data?error=UpdateManufacturerVisibilityFailed";
    }
    return "redirect:/ship-data";
  }

  /**
   * Toggles a ship type's hidden flag. Same failure-redirect pattern as {@link
   * #toggleManufacturerVisibility}.
   *
   * @param id ship type id
   * @param hidden desired new flag value
   * @param redirectAttributes flash attributes carrier
   * @return redirect to {@code /ship-data} (optionally with {@code ?error=...})
   */
  @NotNull
  @PostMapping("/ship-types/{id}/visibility")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  public String toggleShipTypeVisibility(
      @PathVariable @NotNull UUID id,
      @RequestParam boolean hidden,
      RedirectAttributes redirectAttributes) {
    try {
      catalogueClient.setShipTypeHidden(id, hidden);
      redirectAttributes.addFlashAttribute("successToast", "notification.success.save");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Update ShipType visibility failed", e);
      return "redirect:/ship-data?error=UpdateShipTypeVisibilityFailed";
    }
    return "redirect:/ship-data";
  }

  /**
   * Resets the {@code fitted} flag on every ship of the squadron; irreversible, restricted to
   * ADMIN.
   *
   * @param redirectAttributes flash attributes carrier
   * @return redirect to {@code /ship-data}
   */
  @NotNull
  @PostMapping("/reset-fitted")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  public String resetAllFitted(RedirectAttributes redirectAttributes) {
    try {
      catalogueClient.resetAllFitted();
      redirectAttributes.addFlashAttribute("successToast", "notification.success.ship_unfitted");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Reset all fitted failed", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.shipdata.unfit.failed");
    }
    return "redirect:/ship-data";
  }

  /**
   * AJAX twin of {@link #resetAllFitted}: clears the {@code fitted} flag on every ship.
   *
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/reset-fitted", headers = "X-Requested-With=XMLHttpRequest")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  @ResponseBody
  public ResponseEntity<Object> resetAllFittedAjax() {
    return relay(
        log,
        "reset all fitted (ajax)",
        () -> {
          catalogueClient.resetAllFitted();
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * AJAX twin of {@link #toggleShipTypeVisibility}: flips a ship type's hidden flag.
   *
   * @param id ship type id
   * @param hidden the desired new flag value
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/ship-types/{id}/visibility", headers = "X-Requested-With=XMLHttpRequest")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  @ResponseBody
  public ResponseEntity<Object> toggleShipTypeVisibilityAjax(
      @PathVariable @NotNull UUID id, @RequestParam boolean hidden) {
    return relay(
        log,
        "update ShipType visibility (ajax)",
        () -> {
          catalogueClient.setShipTypeHidden(id, hidden);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * AJAX twin of {@link #toggleManufacturerVisibility}: flips a manufacturer's hidden flag.
   *
   * @param id manufacturer id
   * @param hidden the desired new flag value
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(
      value = "/manufacturers/{id}/visibility",
      headers = "X-Requested-With=XMLHttpRequest")
  @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
  @ResponseBody
  public ResponseEntity<Object> toggleManufacturerVisibilityAjax(
      @PathVariable @NotNull UUID id, @RequestParam boolean hidden) {
    return relay(
        log,
        "update Manufacturer visibility (ajax)",
        () -> {
          catalogueClient.setManufacturerHidden(id, hidden);
          return ResponseEntity.noContent().build();
        });
  }
}
