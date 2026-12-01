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

package de.greluc.krt.profit.basetool.frontend.blueprint.client;

import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasReviewRow;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/** Loads pending blueprint import aliases and submits versioned catalogue decisions. */
@Service
@RequiredArgsConstructor
public class BlueprintAliasReviewBackendClient {

  private static final String BASE = "/api/v1/blueprint-alias-reviews";
  private static final ParameterizedTypeReference<PageResponse<BlueprintAliasReviewRow>> PAGE =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Reads a page of pending proposals.
   *
   * @param page zero-based page index
   * @param size maximum rows per page
   * @return the pending proposals, or null for an empty response body
   */
  @Nullable
  public PageResponse<BlueprintAliasReviewRow> pending(int page, int size) {
    return backendApiClient.get(BASE + "?page={page}&size={size}", PAGE, page, size);
  }

  /**
   * Submits the decision for the version displayed to the reviewer.
   *
   * @param id proposal identifier
   * @param request decision and optional replacement product
   */
  public void decide(@NotNull UUID id, @NotNull BlueprintAliasDecisionRequest request) {
    backendApiClient.post(BASE + "/{id}/decision", request, Void.class, id);
  }
}
