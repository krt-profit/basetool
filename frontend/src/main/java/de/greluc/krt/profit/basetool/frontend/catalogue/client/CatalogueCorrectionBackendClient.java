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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.BlueprintProductCorrectionsRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Reads the applied corrections displayed on member pages. */
@Service
@RequiredArgsConstructor
public class CatalogueCorrectionBackendClient {

  /** The catalogues identified by local record id. */
  public enum Kind {
    /** An inventory item. */
    ITEM,
    /** A traded material. */
    MATERIAL,
    /** A ship type. */
    SHIP
  }

  private final BackendApiClient backend;

  /**
   * Reads a batch of records from one catalogue.
   *
   * @param kind the catalogue
   * @param ids the local record ids
   * @return the markers on the requested records
   */
  @NotNull
  public CatalogueCorrectionMarkersDto records(@NotNull Kind kind, @NotNull List<UUID> ids) {
    return backend.get(
        "/api/v1/catalogue/correction-markers/{kind}?ids={ids}",
        CatalogueCorrectionMarkersDto.class,
        kind,
        ids.stream().map(UUID::toString).collect(Collectors.joining(",")));
  }

  /**
   * Reads the markers for the current product of a member's own blueprint.
   *
   * @param id the owned entry id
   * @return the markers keyed by entry id
   */
  @NotNull
  public CatalogueCorrectionMarkersDto ownedBlueprint(@NotNull UUID id) {
    return backend.get(
        "/api/v1/personal-blueprints/{id}/correction-markers",
        CatalogueCorrectionMarkersDto.class,
        id);
  }

  /**
   * Reads the markers of every recipe variant for the displayed products.
   *
   * @param keys the product keys
   * @return the markers by product
   */
  @NotNull
  public CatalogueCorrectionMarkersDto products(@NotNull List<String> keys) {
    return backend.post(
        "/api/v1/blueprints/products/correction-markers",
        new BlueprintProductCorrectionsRequest(keys),
        CatalogueCorrectionMarkersDto.class);
  }
}
