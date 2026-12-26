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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolSlot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintRewardSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDraft;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the blueprint pools of {@code definitions.blueprintPools} with their total weights and the
 * contracts that draw from them (REQ-P4K-106); a contract title is a game-text id resolved once
 * every text table is read.
 */
final class P4kReducedBlueprintPools {

  /** The pools with their slots. */
  static final String POOLS = "definitions.blueprintPools";

  /** The total weight of each pool. */
  static final String WEIGHTS = "projections.blueprintPoolWeights";

  /** The contracts that draw from a pool. */
  static final String SOURCES = "declarations.blueprintRewardSources";

  /** Every dataset this part reads. */
  static final Set<String> PATHS = Set.of(POOLS, WEIGHTS, SOURCES);

  /** The components of a reward source that have another name than their field. */
  private static final Map<String, String> SOURCE_COMPONENTS =
      Map.of("guid", "generatorGuid", "recordPath", "generatorRecordPath");

  private final List<JsonNode> pools = new ArrayList<>();
  private final Map<String, P4kSourced<Double>> weights = new HashMap<>();
  private final Map<String, List<Source>> sources = new HashMap<>();

  /**
   * A row of {@link #SOURCES}.
   *
   * @param named builds the reward source once the texts are known
   * @param holes the components the row does not tell in a usable way
   * @param gap why it does not, or {@code null} when it tells every component
   */
  private record Source(
      @NotNull Function<P4kReducedTexts, P4kBlueprintRewardSource> named,
      @NotNull Set<String> holes,
      @Nullable P4kGap gap) {

    /** Reads a row. */
    @NotNull
    private static Source of(@NotNull JsonNode row) {
      P4kReducedEntry entry = P4kReducedEntry.of(row);
      Function<P4kReducedTexts, P4kBlueprintRewardSource> named = source(entry);
      P4kSourced<?> read = entry.asWhole(named, SOURCE_COMPONENTS);
      P4kDraft<?> draft = read.draft();
      return new Source(named, draft == null ? Set.of() : draft.holes(), read.gap());
    }
  }

  /**
   * Takes one row of a dataset this part reads.
   *
   * @param path the dataset path, one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case POOLS -> pools.add(row);
      case WEIGHTS -> {
        String pool = poolGuid(row);
        if (pool != null) {
          weights.putIfAbsent(pool, P4kReducedCells.sourcedNumber(row.get("totalWeight")));
        }
      }
      case SOURCES -> {
        String pool = poolGuid(row);
        if (pool != null) {
          sources.computeIfAbsent(pool, _ -> new ArrayList<>()).add(Source.of(row));
        }
      }
      default -> throw new IllegalArgumentException("Not a blueprint pool dataset: " + path);
    }
  }

  /**
   * Reads the GUID of the pool a row of {@link #WEIGHTS} or {@link #SOURCES} belongs to.
   *
   * @param row the row
   * @return the GUID, or {@code null} when it cannot be read
   */
  @Nullable
  static String poolGuid(@NotNull JsonNode row) {
    return guidOf(row.get("pool")).value();
  }

  /**
   * Builds the pools in the order of the dataset.
   *
   * @param texts the text tables
   * @param complete whether the catalogue lists the weight and the reward sources of every pool
   * @return the pools
   */
  @NotNull
  List<P4kBlueprintPoolDto> build(@NotNull P4kReducedTexts texts, boolean complete) {
    return pools.stream().map(row -> pool(row, texts, complete)).toList();
  }

  /**
   * Builds one pool with its weight and its reward sources.
   *
   * @param row the pool row
   * @param texts the text tables
   * @param complete whether the catalogue lists the weight and the reward sources of every pool
   * @return the pool
   */
  @NotNull
  private P4kBlueprintPoolDto pool(
      @NotNull JsonNode row, @NotNull P4kReducedTexts texts, boolean complete) {
    String guid = P4kReducedCells.text(row.get("guid"));
    return new P4kBlueprintPoolDto(
        guid,
        P4kReducedCells.text(row.get("className")),
        P4kReducedCells.text(row.get("recordPath")),
        P4kReducedCells.identityOrigin(row),
        P4kReducedEntry.readList(
            row.get("blueprintRewards"),
            Map.of("blueprintRecord", "blueprintGuid"),
            P4kReducedBlueprintPools::slot),
        weights.getOrDefault(guid, P4kSourced.missing(complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN)),
        rewardSources(guid, texts, complete));
  }

  /**
   * Returns the reward sources of a pool.
   *
   * @param guid the pool's GUID, or {@code null}
   * @param texts the text tables
   * @param complete whether the catalogue lists the reward sources of every pool
   * @return the sources in the catalogue's order; a draft with the gap {@link P4kGap#UNREADABLE}
   *     when a cell or the title of one cannot be read, {@link P4kGap#UNKNOWN} while sources may be
   *     missing or one lacks a field
   */
  @NotNull
  private P4kSourced<List<P4kBlueprintRewardSource>> rewardSources(
      @Nullable String guid, @NotNull P4kReducedTexts texts, boolean complete) {
    List<Source> rows = sources.getOrDefault(guid, List.of());
    Set<String> holes = new HashSet<>();
    for (int index = 0; index < rows.size(); index++) {
      String place = "[" + index + "].";
      rows.get(index).holes().forEach(hole -> holes.add(place + hole));
    }
    P4kGap gap =
        rows.stream().anyMatch(source -> source.gap() == P4kGap.UNREADABLE)
            ? P4kGap.UNREADABLE
            : P4kGap.UNKNOWN;
    if (!complete) {
      return P4kSourced.missing(gap);
    }
    List<P4kBlueprintRewardSource> listed =
        rows.stream().map(source -> source.named().apply(texts)).toList();
    P4kValueOrigin origin =
        listed.stream()
            .map(P4kBlueprintRewardSource::origin)
            .reduce(P4kValueOrigin::and)
            .orElse(P4kValueOrigin.ENCRYPTED);
    return P4kReducedTexts.whole(
        P4kSourced.partly(new P4kDraft<>(listed, origin, holes), gap),
        Map.of("title", P4kBlueprintRewardSource::title));
  }

  /**
   * Reads one slot of a pool, a slot without a blueprint included.
   *
   * @param entry the slot
   * @return the slot
   */
  @NotNull
  private static P4kBlueprintPoolSlot slot(@NotNull P4kReducedEntry entry) {
    return new P4kBlueprintPoolSlot(
        entry.in("blueprintRecord").sourced("guid", P4kReducedCells::sourcedGuid),
        entry.sourced("weight", P4kReducedCells::sourcedNumber),
        entry.strictest());
  }

  /**
   * Reads one reward source, its title resolved later.
   *
   * @param entry the source row
   * @return the source once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kBlueprintRewardSource> source(
      @NotNull P4kReducedEntry entry) {
    P4kSourced<String> generatorGuid = entry.sourced("guid", P4kReducedCells::sourcedText);
    P4kSourced<String> generatorPath = entry.sourced("recordPath", P4kReducedCells::sourcedText);
    P4kSourced<String> contractId = entry.sourced("contractId", P4kReducedCells::sourcedText);
    P4kSourced<String> titleId = entry.sourced("title", P4kReducedCells::sourcedText);
    P4kSourced<Double> chance = entry.sourced("chance", P4kReducedCells::sourcedNumber);
    return texts ->
        new P4kBlueprintRewardSource(
            generatorGuid, generatorPath, contractId, texts.resolve(titleId), chance);
  }

  /**
   * Reads the GUID a record link names whatever its status, so a link to a record the catalogue
   * lacks keeps its GUID.
   *
   * @param node the link's cell, or {@code null}
   * @return the GUID with the origin of its cell; the absent value when the link names no GUID
   */
  @NotNull
  private static P4kSourced<String> guidOf(@Nullable JsonNode node) {
    return P4kReducedCells.sourcedGuid(P4kReducedCells.child(node, "guid"));
  }
}
