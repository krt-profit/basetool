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

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintCraftabilityDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintProductDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintBatchCreateRequest;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintBatchResultDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintBulkDeleteResultDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintRecipeDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.PersonalBlueprintUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.kernel.web.StringNormalization;
import de.greluc.krt.profit.basetool.frontend.personalinventory.model.PersonalInventoryItemDto;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.event.Level;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Page controller for the Blueprints sub-page of the personal inventory: the owned-blueprint list
 * plus proxies for product search, batch add, note edit and removal. The owner is always the
 * authenticated caller, derived by the backend from the relayed JWT.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/personal-inventory/blueprints")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class PersonalInventoryBlueprintsPageController {

  /** Page size used when fetching the caller's complete owned-blueprint set page by page. */
  private static final int FETCH_PAGE_SIZE = 500;

  /**
   * Hard upper bound on the number of pages assembled into the full owned set, a safety net against
   * an unbounded loop should the backend ever report an inconsistent page count. At {@link
   * #FETCH_PAGE_SIZE} per page this matches the backend's own {@code size} clamp ({@code 100000}).
   */
  private static final int MAX_PAGES = 200;

  /** Sends the page's blueprint and item-count requests. */
  private final BlueprintBackendClient blueprintClient;

  /**
   * Names the caller's own blueprints live-sync room, which the page subscribes to so a connected
   * application's change appears without a reload.
   *
   * @param principal the caller, or {@code null} when anonymous
   * @return {@code blueprints:<user id>}, or {@code null} without a caller
   */
  @ModelAttribute("blueprintsLiveSyncTopic")
  public @Nullable String blueprintsLiveSyncTopic(
      @AuthenticationPrincipal @Nullable OidcUser principal) {
    String id = CurrentUser.userIdText(principal);
    return id == null ? null : "blueprints:" + id;
  }

  /**
   * Renders the owned-blueprint master-detail with the add dialog and the edit / remove modals. The
   * full page also carries the item count of the sibling „Items" tab.
   *
   * @param q optional case-insensitive product-name filter, echoed into the search input
   * @param fragment when {@code "list"}, only the collection card fragment is rendered for an
   *     in-place AJAX swap (REQ-FE-005); otherwise the full page
   * @param model Thymeleaf model populated with the blueprint list, the filter query and, for the
   *     full page, {@code itemCount}
   * @return the {@code personal-inventory-blueprints} view name, or its {@code blueprintList}
   *     fragment selector
   */
  @NotNull
  @GetMapping
  public String view(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String fragment,
      @NotNull Model model) {
    model.addAttribute("filterQuery", q == null ? "" : q);
    model.addAttribute("blueprints", fetchAllOwned(q));
    if (fragment != null && "list".equalsIgnoreCase(fragment)) {
      return "blueprint/personal-inventory-blueprints :: blueprintList";
    }
    model.addAttribute("itemCount", countItems());
    return "blueprint/personal-inventory-blueprints";
  }

  /**
   * Reads how many personal-inventory items the caller keeps, for the „Items" tab's count.
   *
   * @return the caller's item total, or {@code null} when the backend cannot answer
   */
  @Nullable
  private Long countItems() {
    PageResponse<PersonalInventoryItemDto> page =
        SectionFallback.load(
            log, "personal-inventory-item-count", blueprintClient::inventoryItemCountPage, null);
    return page == null ? null : page.totalElements();
  }

  /**
   * Type-ahead proxy backing the multi-select add. Relays the query to the backend product search
   * and returns the hits (each carrying an owned-by-caller flag). Proxied through the frontend so
   * the same Spring Security session and CSRF policy apply; failures collapse to an empty list so
   * the type-ahead never shows a stack trace.
   *
   * @param q optional case-insensitive product-name substring
   * @param limit optional result cap; defaults to 25 and is clamped to {@code [1, 200]}
   * @return the matching products, or an empty list on any backend failure
   */
  @GetMapping("/search")
  @ResponseBody
  public List<BlueprintProductDto> search(
      @RequestParam(required = false) String q, @RequestParam(required = false) Integer limit) {
    String query = q == null ? "" : q;
    int effectiveLimit = limit == null ? 25 : Math.clamp(limit, 1, 200);
    List<BlueprintProductDto> result =
        SectionFallback.load(
            log,
            Level.DEBUG,
            "blueprint-product-search",
            () -> blueprintClient.searchProducts(query, effectiveLimit),
            null);
    return result == null ? Collections.emptyList() : result;
  }

  /**
   * Recipe proxy backing the expandable "Zutaten &amp; Stats" detail of an owned blueprint. Relays
   * to the backend owned-blueprint recipe endpoint and returns the ingredients + per-quality stat
   * modifiers as JSON; failures collapse to an empty recipe so the detail panel renders a graceful
   * "no data" state rather than a stack trace.
   *
   * @param id owned-blueprint entry id
   * @return the recipe view, or an empty recipe on any backend failure
   */
  @GetMapping("/{id}/recipe")
  @ResponseBody
  public PersonalBlueprintRecipeDto recipe(@PathVariable @NotNull UUID id) {
    PersonalBlueprintRecipeDto result =
        SectionFallback.load(log, "blueprint-recipe", () -> blueprintClient.recipe(id), null);
    return result == null ? emptyRecipe() : result;
  }

  /**
   * Relays the recipe view's branch and qualities to the backend, which computes the values with
   * the p4kx formula (REQ-INV-074). Reads only; a backend error is relayed as its {@code
   * problem+json}.
   *
   * @param id owned-blueprint entry id
   * @param request the chosen branch and qualities
   * @return {@code 200} with the values or the rejection, or the relayed backend error
   */
  @PostMapping(value = "/{id}/recipe/quality", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> recipeQuality(
      @PathVariable @NotNull UUID id, @RequestBody @Valid RecipeQualityRequest request) {
    return relay(
        log,
        "compute blueprint recipe quality " + id,
        () -> ResponseEntity.ok(blueprintClient.recipeQuality(id, request)));
  }

  /**
   * Proxies the backend craftability endpoint: per owned blueprint, the craftable counts, effective
   * quality and missing materials.
   *
   * @param includeRefinery whether the backend folds the caller's open refinery yield into the
   *     {@code *WithRefinery} figures
   * @return the per-blueprint craftability, or an empty list on any backend failure
   */
  @GetMapping("/craftability")
  @ResponseBody
  public List<BlueprintCraftabilityDto> craftability(
      @RequestParam(required = false, defaultValue = "false") boolean includeRefinery) {
    List<BlueprintCraftabilityDto> result =
        SectionFallback.load(
            log,
            "blueprint-craftability",
            () -> blueprintClient.craftability(includeRefinery),
            null);
    return result == null ? Collections.emptyList() : result;
  }

  /**
   * Builds an empty recipe view (no product name, no variants, no groups/ingredients) returned when
   * the backend recipe call fails or yields nothing, so the client always receives a well-formed
   * payload to render the "no data" state.
   *
   * @return an empty recipe DTO
   */
  @NotNull
  private static PersonalBlueprintRecipeDto emptyRecipe() {
    return new PersonalBlueprintRecipeDto(
        null, 0, List.of(), List.of(), List.of(), List.of(), List.of(), null, null, null);
  }

  /**
   * Multi-select batch add. Relays the staged product keys to the backend batch endpoint and
   * returns the summary so the client can toast added / skipped counts and reload the list. AJAX
   * (CSRF-protected) rather than a form post so the user can keep searching and staging before
   * committing.
   *
   * @param productKeys the normalized product keys staged by the user
   * @return the batch result with added and skipped counts
   */
  @PostMapping("/add-selected")
  @ResponseBody
  public PersonalBlueprintBatchResultDto addSelected(@RequestBody List<String> productKeys) {
    List<String> keys = productKeys == null ? List.of() : productKeys;
    if (keys.isEmpty()) {
      return new PersonalBlueprintBatchResultDto(0, 0, 0);
    }
    return blueprintClient.addOwned(new PersonalBlueprintBatchCreateRequest(keys));
  }

  /**
   * Updates the note of an owned blueprint, preserving the acquisition timestamp. A 409 surfaces as
   * the dedicated optimistic-lock toast.
   *
   * @param id blueprint entry id
   * @param note the new note text
   * @param acquiredAt the preserved acquisition instant (ISO-8601), or blank for none
   * @param version the last seen optimistic-lock version
   * @param redirectAttributes flash attributes carrier
   * @return redirect to the Blueprints page
   */
  @NotNull
  @PostMapping("/{id}/update-note")
  public String updateNote(
      @PathVariable @NotNull UUID id,
      @RequestParam(required = false) String note,
      @RequestParam(required = false) String acquiredAt,
      @RequestParam Long version,
      RedirectAttributes redirectAttributes) {
    try {
      blueprintClient.updateOwned(
          id,
          new PersonalBlueprintUpdateRequest(
              parseInstantOrNull(acquiredAt), StringNormalization.blankToNull(note), version));
      redirectAttributes.addFlashAttribute(
          "successToast", "personalInventory.blueprints.toast.noteUpdated");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to update blueprint note {}", id, e);
      redirectAttributes.addFlashAttribute(
          "errorToast", classifyError(e, "personalInventory.blueprints.error.update"));
    }
    return "redirect:/personal-inventory/blueprints";
  }

  /**
   * Removes an owned blueprint from the caller's set.
   *
   * @param id blueprint entry id
   * @param redirectAttributes flash attributes carrier
   * @return redirect to the Blueprints page
   */
  @NotNull
  @PostMapping("/{id}/delete")
  public String delete(@PathVariable @NotNull UUID id, RedirectAttributes redirectAttributes) {
    try {
      blueprintClient.deleteOwned(id);
      redirectAttributes.addFlashAttribute(
          "successToast", "personalInventory.blueprints.toast.removed");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to remove blueprint {}", id, e);
      redirectAttributes.addFlashAttribute(
          "errorToast", classifyError(e, "personalInventory.blueprints.error.remove"));
    }
    return "redirect:/personal-inventory/blueprints";
  }

  /**
   * No-JS handler that clears the caller's removable owned blueprints (REQ-INV-023); auto-granted
   * defaults (REQ-INV-016) are kept by the backend.
   *
   * @param redirectAttributes flash attributes carrier
   * @return redirect to the Blueprints page
   */
  @NotNull
  @PostMapping("/delete-all")
  public String deleteAll(RedirectAttributes redirectAttributes) {
    try {
      blueprintClient.deleteAllOwned();
      redirectAttributes.addFlashAttribute(
          "successToast", "personalInventory.blueprints.toast.removedAll");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to clear all owned blueprints", e);
      redirectAttributes.addFlashAttribute(
          "errorToast", classifyError(e, "personalInventory.blueprints.error.removeAll"));
    }
    return "redirect:/personal-inventory/blueprints";
  }

  /**
   * AJAX twin of {@link #updateNote}, selected by the {@code X-Requested-With} header: updates the
   * note and returns the fresh {@link PersonalBlueprintDto}. A concurrent edit yields a {@code 409}
   * carrying {@code OPTIMISTIC_LOCK}.
   *
   * @param id blueprint entry id
   * @param request the note payload submitted as JSON ({@code acquiredAt}, {@code note}, {@code
   *     version})
   * @return {@code 200} with the persisted blueprint on success, or the relayed backend {@code
   *     problem+json}
   */
  @PostMapping(value = "/{id}/update-note", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> updateNoteAjax(
      @PathVariable @NotNull UUID id, @RequestBody PersonalBlueprintUpdateRequest request) {
    return relay(
        log,
        "update blueprint note " + id + " (ajax)",
        () -> {
          PersonalBlueprintDto dto =
              blueprintClient.updateOwned(
                  id,
                  new PersonalBlueprintUpdateRequest(
                      request.acquiredAt(),
                      StringNormalization.blankToNull(request.note()),
                      request.version()));
          return ResponseEntity.ok(dto);
        });
  }

  /**
   * Header-gated AJAX twin of {@link #delete}: removes an owned blueprint and returns {@code 204}
   * so the page re-renders the collection card via {@code GET
   * /personal-inventory/blueprints?fragment= list} in place (resyncing the counts and the empty
   * state) instead of the classic POST→redirect reload. A backend failure is relayed as {@code
   * problem+json}.
   *
   * @param id blueprint entry id
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{id}/delete", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> deleteAjax(@PathVariable @NotNull UUID id) {
    return relay(
        log,
        "remove blueprint " + id + " (ajax)",
        () -> {
          blueprintClient.deleteOwned(id);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Header-gated AJAX twin of {@link #deleteAll}: clears the caller's removable owned blueprints
   * (REQ-INV-023) and returns the removed count as JSON so {@code
   * personal-inventory-blueprints.html} re-renders the collection card in place (via {@code GET
   * /personal-inventory/blueprints?fragment=list}) and toasts "{n} Blueprints entfernt" — no
   * full-page reload (REQ-FE-001/005). A backend failure is relayed as {@code problem+json}.
   *
   * @return {@code 200} with the removed count on success, or the relayed backend {@code
   *     problem+json}
   */
  @PostMapping(value = "/delete-all", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> deleteAllAjax() {
    return relay(
        log,
        "clear all owned blueprints (ajax)",
        () -> {
          PersonalBlueprintBulkDeleteResultDto result = blueprintClient.deleteAllOwned();
          return ResponseEntity.ok(
              result == null ? new PersonalBlueprintBulkDeleteResultDto(0) : result);
        });
  }

  /**
   * Fetches the caller's complete owned-blueprint set in {@link #FETCH_PAGE_SIZE}-sized pages. A
   * backend failure returns what was gathered so far.
   *
   * @param q optional case-insensitive product-name filter applied server-side
   * @return the caller's owned blueprints across all pages, alphabetically by product name
   */
  @NotNull
  private List<PersonalBlueprintDto> fetchAllOwned(String q) {
    List<PersonalBlueprintDto> all = new ArrayList<>();
    SectionFallback.run(log, "owned-blueprints", () -> collectOwnedPages(q, all));
    return all;
  }

  /**
   * Appends the caller's owned blueprints page by page until the last page, an empty page or {@link
   * #MAX_PAGES}.
   *
   * @param q optional case-insensitive product-name filter applied server-side
   * @param all the list receiving each page's blueprints; keeps what was gathered when a call fails
   */
  private void collectOwnedPages(@Nullable String q, @NotNull List<PersonalBlueprintDto> all) {
    int page = 0;
    while (page < MAX_PAGES) {
      PageResponse<PersonalBlueprintDto> response = fetchOwnedPage(q, page);
      if (response == null || response.content() == null || response.content().isEmpty()) {
        break;
      }
      all.addAll(response.content());
      if (page + 1 >= response.totalPages()) {
        break;
      }
      page++;
    }
  }

  /**
   * Fetches one page of the caller's owned blueprints (the backend derives the owner from the
   * relayed JWT, never the request), sorted alphabetically by product name and optionally filtered
   * by a case-insensitive product-name substring.
   *
   * @param q optional case-insensitive product-name filter
   * @param page zero-based page index
   * @return the requested page of owned blueprints
   */
  private PageResponse<PersonalBlueprintDto> fetchOwnedPage(String q, int page) {
    return blueprintClient.ownedPage(q, FETCH_PAGE_SIZE, page);
  }

  /**
   * Parses an ISO-8601 instant string, tolerating a blank value (returns {@code null}). Invalid
   * input is also treated as {@code null} so a malformed hidden field never blocks a note edit.
   *
   * @param iso the ISO-8601 instant string, or blank
   * @return the parsed instant, or {@code null}
   */
  @Nullable
  private static Instant parseInstantOrNull(String iso) {
    if (iso == null || iso.isBlank()) {
      return null;
    }
    try {
      return Instant.parse(iso.trim());
    } catch (DateTimeParseException _) {
      log.debug("Ignoring unparseable acquiredAt '{}'", iso);
      return null;
    }
  }

  /**
   * Maps backend exceptions to specific toast keys, distinguishing only the 409 optimistic-lock
   * conflict from the supplied generic key.
   *
   * @param e the caught exception
   * @param defaultKey the fallback toast key
   * @return the resolved toast key
   */
  private String classifyError(Exception e, String defaultKey) {
    if (e instanceof BackendServiceException bse && bse.getStatusCode() == 409) {
      return "personalInventory.blueprints.error.conflict";
    }
    return defaultKey;
  }
}
