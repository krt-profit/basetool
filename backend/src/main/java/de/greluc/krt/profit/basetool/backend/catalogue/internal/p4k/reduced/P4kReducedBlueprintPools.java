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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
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

  private final List<JsonNode> pools = new ArrayList<>();
  private final Map<String, P4kSourced<Double>> weights = new HashMap<>();
  private final Map<String, List<Function<P4kReducedTexts, P4kBlueprintRewardSource>>> sources =
      new HashMap<>();

  /** The pools a reward source with an unreadable cell names. */
  private final Set<String> unreadableSources = new HashSet<>();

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
          sources.computeIfAbsent(pool, _ -> new ArrayList<>()).add(source(row));
          if (!P4kReducedCells.unreadable(row, "").isEmpty()) {
            unreadableSources.add(pool);
          }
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
        P4kReducedCells.sourcedList(row.get("blueprintRewards"), P4kReducedBlueprintPools::slot),
        weights.getOrDefault(guid, P4kSourced.missing(complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN)),
        rewardSources(guid, texts, complete));
  }

  /**
   * Returns the reward sources of a pool.
   *
   * @param guid the pool's GUID, or {@code null}
   * @param texts the text tables
   * @param complete whether the catalogue lists the reward sources of every pool
   * @return the sources in the catalogue's order; {@link P4kGap#UNREADABLE} when a cell or the
   *     title of one cannot be read, {@link P4kGap#UNKNOWN} while sources may be missing
   */
  @NotNull
  private P4kSourced<List<P4kBlueprintRewardSource>> rewardSources(
      @Nullable String guid, @NotNull P4kReducedTexts texts, boolean complete) {
    if (unreadableSources.contains(guid)) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    if (!complete) {
      return P4kSourced.missing(P4kGap.UNKNOWN);
    }
    List<P4kBlueprintRewardSource> listed =
        sources.getOrDefault(guid, List.of()).stream().map(source -> source.apply(texts)).toList();
    return P4kReducedTexts.whole(
        new P4kSourced<>(
            listed,
            listed.stream()
                .map(P4kBlueprintRewardSource::origin)
                .reduce(P4kValueOrigin::and)
                .orElse(P4kValueOrigin.ENCRYPTED)),
        source -> Stream.of(source.title()));
  }

  /**
   * Reads one slot of a pool, a slot without a blueprint included.
   *
   * @param cell the slot's cell
   * @return the slot
   */
  @NotNull
  private static P4kBlueprintPoolSlot slot(@NotNull JsonNode cell) {
    JsonNode entry = P4kReducedCells.value(cell);
    return new P4kBlueprintPoolSlot(
        guidOf(entry.get("blueprintRecord")),
        P4kReducedCells.sourcedNumber(entry.get("weight")),
        P4kReducedCells.strictest(cell));
  }

  /**
   * Reads one reward source, its title resolved later.
   *
   * @param row the source row
   * @return the source once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kBlueprintRewardSource> source(@NotNull JsonNode row) {
    P4kSourced<String> generatorGuid = P4kReducedCells.sourcedText(row.get("guid"));
    P4kSourced<String> generatorPath = P4kReducedCells.sourcedText(row.get("recordPath"));
    P4kSourced<String> contractId = P4kReducedCells.sourcedText(row.get("contractId"));
    P4kSourced<String> titleId = P4kReducedCells.sourcedText(row.get("title"));
    P4kSourced<Double> chance = P4kReducedCells.sourcedNumber(row.get("chance"));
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
