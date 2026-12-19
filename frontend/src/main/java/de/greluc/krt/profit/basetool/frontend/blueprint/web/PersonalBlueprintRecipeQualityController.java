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
import de.greluc.krt.profit.basetool.frontend.blueprint.model.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses;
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

/**
 * AJAX proxy of the recipe view's values by crafting quality (REQ-INV-075): relays the chosen
 * branch and qualities of an owned blueprint to the backend, which computes the values with the
 * p4kx formula (REQ-INV-074). The backend derives the owner from the relayed JWT.
 */
@RestController
@RequestMapping("/personal-inventory/blueprints")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class PersonalBlueprintRecipeQualityController {

  /** Sends the recipe-quality request to the backend. */
  private final BlueprintBackendClient blueprintClient;

  /**
   * Relays the recipe view's branch and qualities to the backend. Reads only; a backend error is
   * relayed as its {@code problem+json}.
   *
   * @param id owned-blueprint entry id
   * @param request the chosen branch and qualities
   * @return {@code 200} with the values or the rejection, or the relayed backend error
   */
  @PostMapping(value = "/{id}/recipe/quality", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> recipeQuality(
      @PathVariable @NotNull UUID id, @RequestBody @Valid RecipeQualityRequest request) {
    return BackendErrorResponses.relay(
        log,
        "compute blueprint recipe quality " + id,
        () -> ResponseEntity.ok(blueprintClient.recipeQuality(id, request)));
  }
}
