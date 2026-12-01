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

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintAliasReviewBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Relays catalogue administrators' decisions on global Blueprint name mappings. */
@RestController
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@RequestMapping("/admin/blueprint-alias-reviews")
@RequiredArgsConstructor
@Slf4j
public class AdminBlueprintAliasDecisionController {

  private final BlueprintAliasReviewBackendClient reviews;

  /**
   * Relays a reviewer decision with its original version.
   *
   * @param id identifier of the displayed proposal
   * @param request the decision and replacement product for retargeting
   * @return no content on success, or the backend problem
   */
  @PostMapping("/{id}/decision")
  public ResponseEntity<Object> decide(
      @PathVariable @NotNull UUID id, @RequestBody @Valid BlueprintAliasDecisionRequest request) {
    return relay(
        log,
        "decide blueprint alias",
        () -> {
          reviews.decide(id, request);
          return ResponseEntity.noContent().build();
        });
  }
}
