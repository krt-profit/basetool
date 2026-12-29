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

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueCorrectionBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueCorrectionBackendClient.Kind;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.CatalogueCorrectionMarkerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Loads applied correction markers for the records visible on one member page. */
@Component
@RequiredArgsConstructor
@Slf4j
public class CatalogueCorrectionMarkers {

  private static final int BATCH_SIZE = 100;
  private static final Page UNAVAILABLE = new Page(false, Map.of());

  private final CatalogueCorrectionBackendClient client;

  /**
   * The correction section of the page.
   *
   * @param available whether every batch was read
   * @param byRecord the markers keyed by local id or product key
   */
  public record Page(boolean available, Map<String, List<CatalogueCorrectionMarkerDto>> byRecord) {}

  /**
   * Looks up the markers on one catalogue page.
   *
   * @param kind the catalogue
   * @param ids the local ids on the page
   * @return the page's correction section
   */
  @NotNull
  public Page records(@NotNull Kind kind, @NotNull Collection<UUID> ids) {
    return load(ids, batch -> client.records(kind, batch));
  }

  /**
   * Looks up the selected blueprint by its owned entry id across product key changes.
   *
   * @param id the owned entry id
   * @return the detail pane's correction section
   */
  @NotNull
  public Page ownedBlueprint(@NotNull UUID id) {
    return load(List.of(id), batch -> client.ownedBlueprint(batch.getFirst()));
  }

  /**
   * Looks up the markers for the recipes of each product on the page.
   *
   * @param productKeys the product keys on the page
   * @return the page's correction section
   */
  @NotNull
  public Page products(@NotNull Collection<String> productKeys) {
    return load(productKeys, client::products);
  }

  /**
   * Reads distinct keys within the API limit without presenting a partial set as complete.
   *
   * @param keys the displayed keys
   * @param read the batch reader
   * @param <T> the type of the key
   * @return the complete marker set or an unavailable section
   */
  @NotNull
  private static <T> Page load(
      @NotNull Collection<T> keys, @NotNull Function<List<T>, CatalogueCorrectionMarkersDto> read) {
    return SectionFallback.load(
        log,
        "catalogue-corrections",
        () -> {
          List<T> unique = keys.stream().distinct().toList();
          Map<String, List<CatalogueCorrectionMarkerDto>> results = new HashMap<>();
          for (int start = 0; start < unique.size(); start += BATCH_SIZE) {
            List<T> batch = unique.subList(start, Math.min(start + BATCH_SIZE, unique.size()));
            read.apply(batch)
                .byRecord()
                .forEach((key, markers) -> results.put(key, List.copyOf(markers)));
          }
          return new Page(true, Map.copyOf(results));
        },
        UNAVAILABLE);
  }
}
