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

package de.greluc.krt.profit.basetool.backend.blueprint.web;

import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportPreviewDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintCreateRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintCraftabilityDto;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintCraftabilityService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportApplyRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportResultDto;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintImportService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintUploadPreviewService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintBatchCreateRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintBatchResult;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintBulkDeleteResult;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintRecipeResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintService;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.PersonalBlueprintUpdateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST endpoints for the caller's personal-blueprint set. The owner always comes from the JWT
 * {@code sub}, never from the request.
 */
@RestController
@RequestMapping("/api/v1/personal-blueprints")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Personal Blueprints", description = "Per-user owned crafting blueprints (#327).")
@SecurityRequirement(name = "bearer-jwt")
public class PersonalBlueprintController {

  private final PersonalBlueprintService service;
  private final BlueprintImportService importService;
  private final BlueprintUploadPreviewService uploadPreviewService;
  private final BlueprintCraftabilityService craftabilityService;

  /**
   * Lists the caller's owned blueprints (paginated, sortable, optional product-name filter).
   *
   * @param page optional zero-based page index
   * @param size optional page size
   * @param sort optional sort expression over the whitelist
   * @param q optional case-insensitive product-name filter
   * @param ownerUserId the caller's {@code app_user.id}
   * @return paged response DTOs
   */
  @GetMapping
  @Operation(summary = "List the caller's owned blueprints (paginated, sortable, name filter).")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Paginated list of the caller's blueprints."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public PageResponse<PersonalBlueprintResponse> list(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort,
      @RequestParam(required = false) String q,
      @CurrentUserId UUID ownerUserId) {
    Pageable pageable =
        PaginationUtil.createPageRequest(
            page,
            size,
            sort,
            PersonalBlueprintService.SORTABLE_FIELDS,
            PersonalBlueprintService.DEFAULT_SORT_FIELD);
    Page<PersonalBlueprintResponse> result = service.listOwn(ownerUserId, q, pageable);
    return PageResponse.of(result);
  }

  /**
   * Adds a single blueprint to the caller's owned set.
   *
   * @param request the add payload
   * @param ownerUserId the caller's {@code app_user.id}
   * @return the persisted DTO
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Add a blueprint to the caller's owned set.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "Blueprint added."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "404", description = "Product key matches no active product."),
    @ApiResponse(responseCode = "409", description = "Blueprint already owned.")
  })
  public PersonalBlueprintResponse add(
      @Valid @RequestBody PersonalBlueprintCreateRequest request, @CurrentUserId UUID ownerUserId) {
    return service.add(ownerUserId, request);
  }

  /**
   * Adds several blueprints in one call (multi-select). Already-owned / unresolvable keys are
   * skipped, not rejected; the response summarizes the outcome.
   *
   * @param request the batch of product keys
   * @param ownerUserId the caller's {@code app_user.id}
   * @return a summary of added vs. skipped keys
   */
  @PostMapping("/batch")
  @Operation(summary = "Add several blueprints at once (multi-select); skips owned/unknown keys.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Batch processed; see the summary."),
    @ApiResponse(responseCode = "400", description = "Validation failed.")
  })
  public PersonalBlueprintBatchResult addBatch(
      @NotNull @Valid @RequestBody PersonalBlueprintBatchCreateRequest request,
      @CurrentUserId UUID ownerUserId) {
    return service.addBatch(ownerUserId, request.productKeys());
  }

  /**
   * Updates an owned blueprint's acquisition date / note.
   *
   * @param id entry id
   * @param request the update payload (carries the expected version)
   * @param ownerUserId the caller's {@code app_user.id}
   * @return the persisted DTO
   */
  @PutMapping("/{id}")
  @Operation(summary = "Update an owned blueprint's acquisition date / note.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Blueprint updated."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "404", description = "Not found or not owned by caller."),
    @ApiResponse(responseCode = "409", description = "Optimistic lock conflict.")
  })
  public PersonalBlueprintResponse update(
      @PathVariable UUID id,
      @Valid @RequestBody PersonalBlueprintUpdateRequest request,
      @CurrentUserId UUID ownerUserId) {
    return service.update(ownerUserId, id, request);
  }

  /**
   * Removes a blueprint from the caller's owned set.
   *
   * @param id entry id
   * @param ownerUserId the caller's {@code app_user.id}
   */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Remove a blueprint from the caller's owned set.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Blueprint removed."),
    @ApiResponse(responseCode = "404", description = "Not found or not owned by caller.")
  })
  public void delete(@PathVariable UUID id, @CurrentUserId UUID ownerUserId) {
    service.delete(ownerUserId, id);
  }

  /**
   * Removes all of the caller's removable owned blueprints (REQ-INV-023), keeping the auto-granted
   * default blueprints (REQ-INV-016).
   *
   * @param ownerUserId the caller's {@code app_user.id}
   * @return the count of removed blueprints; {@code 0} when only defaults remained
   */
  @NotNull
  @DeleteMapping
  @Operation(
      summary = "Clear the caller's removable owned blueprints (keeps auto-granted defaults).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Removable blueprints cleared; the removed count is returned."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public PersonalBlueprintBulkDeleteResult deleteAll(@CurrentUserId UUID ownerUserId) {
    return new PersonalBlueprintBulkDeleteResult(service.deleteAllOwn(ownerUserId));
  }

  /**
   * Reads the applied corrections of the recipes of one owned blueprint.
   *
   * @param id the owned-blueprint entry id
   * @param ownerUserId the caller's user id
   * @return the correction markers keyed by the owned entry id
   */
  @GetMapping("/{id}/correction-markers")
  @Operation(summary = "Read the recipe corrections of an owned blueprint.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Markers keyed by owned entry id."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "404", description = "Not found or not owned by caller.")
  })
  public CatalogueCorrectionMarkersDto ownedCorrectionMarkers(
      @PathVariable UUID id, @CurrentUserId UUID ownerUserId) {
    return service.correctionsForOwn(ownerUserId, id);
  }

  /**
   * Returns the SC Wiki recipe graph (ingredients + per-quality stat contributions) of one of the
   * caller's owned blueprints. A foreign or unknown id yields 404.
   *
   * @param id owned-blueprint entry id
   * @param ownerUserId the caller's {@code app_user.id}
   * @return the recipe view for the owned product
   */
  @GetMapping("/{id}/recipe")
  @Operation(
      summary =
          "Get the recipe (ingredients + per-quality stat contributions) of an owned blueprint.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Recipe view for the owned blueprint."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "404", description = "Not found or not owned by caller.")
  })
  public PersonalBlueprintRecipeResponse recipe(
      @PathVariable UUID id, @CurrentUserId UUID ownerUserId) {
    return service.recipeForOwn(ownerUserId, id);
  }

  /**
   * Computes the values of one of the caller's owned blueprints at a branch and crafting qualities
   * with the p4kx formula (REQ-INV-074). Reads only; a foreign or unknown id yields 404.
   *
   * @param id owned-blueprint entry id
   * @param request the chosen branch and qualities
   * @param ownerUserId the caller's {@code app_user.id}
   * @return the values, or the rejection of the qualities
   */
  @PostMapping("/{id}/recipe/quality")
  @Operation(
      summary = "Compute an owned blueprint's values at chosen crafting qualities (formula v1).")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Values or the rejection of the qualities."),
    @ApiResponse(responseCode = "400", description = "Malformed request."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "404", description = "Not found or not owned by caller.")
  })
  public RecipeQualityResponse recipeQuality(
      @PathVariable UUID id,
      @Valid @RequestBody RecipeQualityRequest request,
      @CurrentUserId UUID ownerUserId) {
    return service.recipeQualityForOwn(ownerUserId, id, request);
  }

  /**
   * Returns, per owned blueprint, whether and how often it can be crafted from the caller's own
   * stock (REQ-INV-048). Evaluates RESOURCE ingredients and PIECE-material-bridged ITEM ingredients
   * (ADR-0046); craftable sub-assemblies and unresolved items are not evaluated.
   *
   * @param includeRefinery whether to add the caller's {@code OPEN}/{@code IN_PROGRESS} refinery
   *     yield to the {@code *WithRefinery} figures (default {@code false})
   * @param userId the caller's {@code app_user.id}, scoping blueprints, stock and refinery yield
   * @return one craftability entry per owned blueprint
   */
  @GetMapping("/craftability")
  @Operation(
      summary =
          "Craftability of the caller's owned blueprints from their own stock (RESOURCE + bridged"
              + " PIECE items).")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Per-blueprint craftability for the caller."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public List<BlueprintCraftabilityDto> craftability(
      @RequestParam(name = "includeRefinery", required = false, defaultValue = "false")
          boolean includeRefinery,
      @CurrentUserId UUID userId) {
    return craftabilityService.computeForOwner(userId, includeRefinery);
  }

  /**
   * Previews a blueprint export import (SCMDB log-watcher or Basetool Blueprint Extractor JSON):
   * parses the uploaded file, matches each blueprint name against the master product list, and
   * returns per-name resolution rows for the caller to review. Nothing is persisted.
   *
   * @param file the uploaded blueprint export JSON
   * @param ownerUserId the acting member's JWT {@code sub} claim
   * @return the per-name preview with status counts
   */
  @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(summary = "Preview a blueprint import (SCMDB or BP Extractor JSON; no writes).")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Preview computed."),
    @ApiResponse(responseCode = "400", description = "File empty, malformed, or wrong format."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public BlueprintImportPreviewDto previewImport(
      @RequestParam("file") @NotNull MultipartFile file, @CurrentUserId UUID ownerUserId) {
    return uploadPreviewService.preview(ownerUserId, file);
  }

  /**
   * Applies the caller's reviewed import resolutions: creates the missing owned-blueprint rows and
   * learns an alias for every manual pick. Blank or unresolvable choices are skipped.
   *
   * @param request the per-name resolutions
   * @param ownerUserId the caller's {@code app_user.id}
   * @return a summary of added / learned / skipped / already-owned counts
   */
  @PostMapping("/import/apply")
  @Operation(summary = "Apply reviewed import resolutions; learns aliases for manual picks.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Import applied; see the summary."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required.")
  })
  public BlueprintImportResultDto applyImport(
      @NotNull @Valid @RequestBody BlueprintImportApplyRequest request,
      @CurrentUserId UUID ownerUserId) {
    return importService.applyImport(ownerUserId, request.resolutions());
  }
}
