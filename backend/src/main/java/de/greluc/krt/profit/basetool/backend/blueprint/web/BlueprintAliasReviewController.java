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

import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasReviewRow;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasReviews;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Allows catalogue administrators to review personal blueprint name proposals. */
@RestController
@RequestMapping("/api/v1/blueprint-alias-reviews")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Blueprint Alias Reviews")
@SecurityRequirement(name = "bearer-jwt")
public class BlueprintAliasReviewController {

  private final BlueprintAliasReviews reviews;

  /**
   * Lists the pending choices in submission order.
   *
   * @param page zero-based page index
   * @param size requested page size
   * @return the review page with member counts
   */
  @GetMapping
  @Operation(summary = "List personal blueprint alias proposals for review.")
  public PageResponse<BlueprintAliasReviewRow> pending(
      @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
    return PageResponse.of(reviews.pending(PaginationUtil.createUnsortedPageRequest(page, size)));
  }

  /**
   * Accepts, declines or changes the global target of a proposed spelling.
   *
   * @param id proposal identifier
   * @param request review decision and expected version
   */
  @PostMapping("/{id}/decision")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Decide whether a proposed blueprint alias is published.")
  public void decide(
      @PathVariable UUID id, @Valid @RequestBody BlueprintAliasDecisionRequest request) {
    reviews.decide(id, request);
  }
}
