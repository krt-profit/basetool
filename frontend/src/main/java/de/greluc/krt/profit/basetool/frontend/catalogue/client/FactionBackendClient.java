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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.FactionLinkAdminDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.FactionUexLinkRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.UexFactionOptionDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the admin factions (REQ-P4K-110): the P4K faction reputations with their
 * UEX faction links, a UEX faction search, and a link set, cleared or released by hand.
 */
@Service
@RequiredArgsConstructor
public class FactionBackendClient {

  /** The admin factions base path. */
  private static final String BASE = "/api/v1/catalog/admin/factions";

  private static final ParameterizedTypeReference<PageResponse<FactionLinkAdminDto>> FACTION_PAGE =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<UexFactionOptionDto>> UEX_FACTIONS =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * Reads one page of the faction reputations ordered by class name; an absent filter is left out
   * of the query, so the backend reads it as "all".
   *
   * @param query a fragment of the English name or the class name, or {@code null}
   * @param unlinkedOnly whether only faction reputations without a UEX faction are listed
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<FactionLinkAdminDto> factions(
      @Nullable String query, boolean unlinkedOnly, int page, int size) {
    QueryTemplate uri =
        new QueryTemplate(BASE)
            .param("page", page)
            .param("size", size)
            .param("unlinkedOnly", unlinkedOnly)
            .param("query", query);
    return backendApiClient.get(uri.template(), FACTION_PAGE, uri.variables());
  }

  /**
   * Finds the UEX factions whose name contains a fragment.
   *
   * @param query the fragment
   * @return the UEX factions, or {@code null} when the backend sent no body
   */
  @Nullable
  public List<UexFactionOptionDto> uexFactions(@NotNull String query) {
    return backendApiClient.get(BASE + "/uex-factions?query={query}", UEX_FACTIONS, query);
  }

  /**
   * Sets, clears or releases a faction reputation's UEX faction link.
   *
   * @param id the faction reputation
   * @param request the change and the link the admin saw
   * @return the faction reputation after the change, or {@code null} when the backend sent no body
   */
  @Nullable
  public FactionLinkAdminDto changeLink(@NotNull UUID id, @NotNull FactionUexLinkRequest request) {
    return backendApiClient.put(BASE + "/{id}/uex-link", request, FactionLinkAdminDto.class, id);
  }
}
