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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessFold;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessHit.FoundBy;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The folded names of every map object, matched as {@code starmap-search.js} matches them on the
 * map: an object's own names first, then those of its terminals and shops (REQ-MAP-022).
 */
final class StarmapPlaceIndex {

  private static final String BY_TERMINAL = "starmap.page.by.terminal";
  private static final String BY_SHOP = "starmap.page.by.shop";

  /** The starmap the names were read from; a newer one is another instance. */
  private final StarmapResponse source;

  /** Every map object with its folded names. */
  @Unmodifiable private final List<Entry> entries;

  private StarmapPlaceIndex(@NotNull StarmapResponse source) {
    this.source = source;
    this.entries =
        source.systems().stream()
            .flatMap(system -> system.objects().stream())
            .map(Entry::of)
            .toList();
  }

  /**
   * Folds the names of a starmap, unless a known index already holds them.
   *
   * @param starmap the starmap
   * @param known the index at hand, or {@code null}
   * @return the index of this starmap
   */
  static @NotNull StarmapPlaceIndex of(
      @NotNull StarmapResponse starmap, @Nullable StarmapPlaceIndex known) {
    return known != null && known.source == starmap ? known : new StarmapPlaceIndex(starmap);
  }

  /**
   * Finds the objects a term names, the best match first and equal ones by name.
   *
   * @param term the term as typed
   * @param limit the most places to return
   * @return the places found
   */
  @NotNull
  List<Place> find(@NotNull String term, int limit) {
    String folded = QuickAccessFold.fold(term);
    return entries.stream()
        .map(entry -> entry.match(folded))
        .filter(Objects::nonNull)
        .sorted(Comparator.comparing(Match::rank).thenComparing(match -> match.entry().name()))
        .limit(limit)
        .map(match -> new Place(match.entry().id(), match.entry().shownName(), match.foundBy()))
        .toList();
  }

  /**
   * A place that was found.
   *
   * @param id the map object
   * @param name its name
   * @param foundBy the terminal or shop that was found, or {@code null} for the place itself
   */
  record Place(@NotNull UUID id, @NotNull String name, @Nullable FoundBy foundBy) {}

  /** How well a term matches, the best first. */
  private enum Rank {
    NAME_START,
    NAME,
    OTHER_NAME,
    PART
  }

  private record Match(@NotNull Entry entry, @NotNull Rank rank, @Nullable FoundBy foundBy) {}

  private record Part(@NotNull List<String> folded, @NotNull FoundBy foundBy) {

    static @NotNull Part of(
        @NotNull String labelKey, @NotNull String name, @NotNull String... otherNames) {
      return new Part(
          Stream.concat(Stream.of(name), Arrays.stream(otherNames))
              .map(QuickAccessFold::fold)
              .toList(),
          new FoundBy(labelKey, name));
    }

    boolean contains(@NotNull String term) {
      return folded.stream().anyMatch(name -> name.contains(term));
    }
  }

  private record Entry(
      @NotNull UUID id,
      @NotNull String shownName,
      @NotNull String name,
      @NotNull List<String> otherNames,
      @NotNull List<Part> parts) {

    static @NotNull Entry of(@NotNull StarmapObjectDto object) {
      Stream<String> uexNames =
          object.uexNames().stream()
              .flatMap(uex -> Stream.of(uex.name(), uex.code(), uex.nickname()));
      return new Entry(
          object.id(),
          object.name(),
          QuickAccessFold.fold(object.name()),
          Stream.concat(Stream.of(object.nameDe(), object.storagePlace()), uexNames)
              .filter(Objects::nonNull)
              .map(QuickAccessFold::fold)
              .toList(),
          Stream.concat(
                  object.terminals().stream()
                      .map(terminal -> Part.of(BY_TERMINAL, terminal.name())),
                  object.shops().stream()
                      .map(shop -> Part.of(BY_SHOP, shop.name(), shop.gameName())))
              .toList());
    }

    @Nullable
    Match match(@NotNull String term) {
      if (name.startsWith(term)) {
        return new Match(this, Rank.NAME_START, null);
      }
      if (name.contains(term)) {
        return new Match(this, Rank.NAME, null);
      }
      if (otherNames.stream().anyMatch(other -> other.contains(term))) {
        return new Match(this, Rank.OTHER_NAME, null);
      }
      return parts.stream()
          .filter(part -> part.contains(term))
          .findFirst()
          .map(part -> new Match(this, Rank.PART, part.foundBy()))
          .orElse(null);
    }
  }
}
