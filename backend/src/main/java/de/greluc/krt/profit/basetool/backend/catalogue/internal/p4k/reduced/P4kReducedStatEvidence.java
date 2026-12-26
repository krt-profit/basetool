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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * What the rows of the stat sources say about their values: their strictest origin (REQ-P4K-085)
 * and the values the import cannot use (REQ-P4K-003).
 */
final class P4kReducedStatEvidence {

  private final Map<String, Map<P4kStatSource, Evidence>> owned = new HashMap<>();
  private final Map<Long, Evidence> ammunition = new HashMap<>();
  private final Map<String, Evidence> macros = new HashMap<>();

  /**
   * The evidence of the rows of one source.
   *
   * @param origin their strictest origin
   * @param unreadable the dataset and path of each value the import cannot use
   * @param whole whether every row has the fields the import reads
   */
  record Evidence(
      @NotNull P4kValueOrigin origin,
      @NotNull @Unmodifiable Set<String> unreadable,
      boolean whole) {

    /** The evidence of a source without a row. */
    static final Evidence NONE = new Evidence(P4kValueOrigin.ENCRYPTED, Set.of(), true);

    /**
     * Copies the paths.
     *
     * @param origin the strictest origin
     * @param unreadable the paths
     * @param whole whether every row has the fields the import reads
     */
    Evidence {
      unreadable = Set.copyOf(unreadable);
    }

    /**
     * Whether the rows tell every value the import reads from them.
     *
     * @return {@code false} when a value cannot be used or a field is missing
     */
    boolean isTold() {
      return whole && unreadable.isEmpty();
    }

    /**
     * The evidence of a value something else has to tell and does not.
     *
     * @param path the path of what is not told
     * @return the evidence of an unusable value
     */
    @NotNull
    static Evidence untold(@NotNull String path) {
      return new Evidence(P4kValueOrigin.ENCRYPTED, Set.of(path), true);
    }

    /**
     * Joins the evidence of further rows.
     *
     * @param other the other evidence
     * @return the evidence of both
     */
    @NotNull
    Evidence and(@NotNull Evidence other) {
      Set<String> all = new HashSet<>(unreadable);
      all.addAll(other.unreadable);
      return new Evidence(origin.and(other.origin), all, whole && other.whole);
    }
  }

  /**
   * Takes a row an item owns.
   *
   * @param owner the item's GUID
   * @param source the row's stat source
   * @param path the row's dataset path
   * @param row the row
   */
  void acceptOwned(
      @NotNull String owner,
      @NotNull P4kStatSource source,
      @NotNull String path,
      @NotNull JsonNode row) {
    owned
        .computeIfAbsent(owner, _ -> new EnumMap<>(P4kStatSource.class))
        .merge(source, read(path, row), Evidence::and);
  }

  /**
   * Takes an ammunition row.
   *
   * @param index the ammunition's record index
   * @param path the row's dataset path
   * @param row the row
   */
  void acceptAmmunition(long index, @NotNull String path, @NotNull JsonNode row) {
    ammunition.merge(index, read(path, row), Evidence::and);
  }

  /**
   * Takes a damage resistance macro row.
   *
   * @param guid the macro's GUID
   * @param path the row's dataset path
   * @param row the row
   */
  void acceptMacro(@NotNull String guid, @NotNull String path, @NotNull JsonNode row) {
    macros.merge(guid, read(path, row), Evidence::and);
  }

  /**
   * Returns the evidence of the rows an item owns.
   *
   * @param owner the item's GUID
   * @return the evidence by stat source, a copy the caller may extend
   */
  @NotNull
  Map<P4kStatSource, Evidence> owned(@NotNull String owner) {
    Map<P4kStatSource, Evidence> sources = new EnumMap<>(P4kStatSource.class);
    sources.putAll(owned.getOrDefault(owner, Map.of()));
    return sources;
  }

  /**
   * Returns the evidence of an ammunition's rows.
   *
   * @param index the ammunition's record index
   * @return the evidence, an unusable link without a row
   */
  @NotNull
  Evidence ammunition(long index) {
    return ammunition.getOrDefault(index, Evidence.untold("ammoDefinitions.recordIndex"));
  }

  /**
   * Returns the evidence of a damage resistance macro's rows.
   *
   * @param guid the macro's GUID
   * @return the evidence, an unusable link without a row
   */
  @NotNull
  Evidence macro(@NotNull String guid) {
    return macros.getOrDefault(guid, Evidence.untold("damageResistanceMacros.source.guid"));
  }

  /**
   * Lists the origins of some sources.
   *
   * @param sources the evidence by stat source
   * @return the origin of each source
   */
  @NotNull
  @Unmodifiable
  static Map<P4kStatSource, P4kValueOrigin> origins(@NotNull Map<P4kStatSource, Evidence> sources) {
    Map<P4kStatSource, P4kValueOrigin> origins = new EnumMap<>(P4kStatSource.class);
    sources.forEach((source, evidence) -> origins.put(source, evidence.origin()));
    return Map.copyOf(origins);
  }

  /**
   * Lists the sources that do not tell every value.
   *
   * @param sources the evidence by stat source
   * @return the paths of the values the import cannot use by source, none for a source that only
   *     lacks a field
   */
  @NotNull
  @Unmodifiable
  static Map<P4kStatSource, Set<String>> unreadable(@NotNull Map<P4kStatSource, Evidence> sources) {
    Map<P4kStatSource, Set<String>> unreadable = new EnumMap<>(P4kStatSource.class);
    sources.forEach((source, evidence) -> {
      if (!evidence.isTold()) {
        unreadable.put(source, evidence.unreadable());
      }
    });
    return Map.copyOf(unreadable);
  }

  @NotNull
  private static Evidence read(@NotNull String path, @NotNull JsonNode row) {
    return new Evidence(
        P4kReducedCells.strictest(row),
        P4kReducedStatForms.unusable(path, row),
        P4kReducedStatForms.isWhole(path, row));
  }
}
