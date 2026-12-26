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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockBlock;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Combines what the stock sources hold at a place (REQ-MAP-020). A section without entries is left
 * out, so a caller cannot tell stock they may not see from none.
 */
@Service
@Transactional(readOnly = true)
public class StarmapStockService {

  /** How many rows a section shows at once. */
  static final int ROWS_PER_PAGE = 20;

  private final StarmapPlaces places;
  private final Map<MapStockSection, MapStockSource> sources;

  /**
   * Orders the sources by their section.
   *
   * @param places finds the places of the starmap
   * @param sources the sources of the other modules, one per section
   */
  StarmapStockService(@NotNull StarmapPlaces places, @NotNull List<MapStockSource> sources) {
    this.places = places;
    this.sources =
        sources.stream()
            .collect(
                Collectors.toMap(
                    MapStockSource::section,
                    Function.identity(),
                    (one, other) -> {
                      throw new IllegalStateException(
                          "Two stock sources fill " + one.section() + ": " + one + ", " + other);
                    },
                    () -> new EnumMap<>(MapStockSection.class)));
  }

  /**
   * Reads the caller's stock at a place.
   *
   * @param id the starmap object
   * @return the stock, or empty for an object that is no place on the starmap
   */
  @NotNull
  public Optional<StarmapStockDto> read(@NotNull UUID id) {
    return places.onMap(id).map(_ -> stockAt(id));
  }

  /**
   * Reads one page of a section.
   *
   * @param id the starmap object
   * @param section the section
   * @param page the zero-based page
   * @return the section with that page's rows, or empty when it has no entry for the caller
   */
  @NotNull
  public Optional<StarmapStockSectionDto> page(
      @NotNull UUID id, @NotNull MapStockSection section, int page) {
    return places
        .onMap(id)
        .flatMap(_ -> Optional.ofNullable(sources.get(section)))
        .map(source -> source.read(id, PageRequest.of(page, ROWS_PER_PAGE)))
        .filter(answer -> answer.entries() > 0)
        .map(answer -> StarmapStockSectionDto.of(section, answer));
  }

  /**
   * Reads the places where the caller has stock.
   *
   * @param block whose stock to read
   * @return the places of each source with any; a source without one is left out
   */
  @NotNull
  public StarmapStockPlacesDto places(@NotNull MapStockBlock block) {
    return new StarmapStockPlacesDto(
        sources.values().stream()
            .filter(source -> source.section().getBlock() == block)
            .map(source -> new StarmapStockPlacesSectionDto(source.section(), source.places()))
            .filter(section -> !section.places().isEmpty())
            .toList());
  }

  @NotNull
  private StarmapStockDto stockAt(@NotNull UUID id) {
    List<StarmapStockSectionDto> sections = new ArrayList<>();
    long entries = 0;
    for (MapStockSource source : sources.values()) {
      MapStockPage answer = source.read(id, PageRequest.of(0, ROWS_PER_PAGE));
      if (answer.entries() > 0) {
        sections.add(StarmapStockSectionDto.of(source.section(), answer));
        entries += answer.entries() - answer.ownEntries();
      }
    }
    return new StarmapStockDto(entries, List.copyOf(sections));
  }
}
