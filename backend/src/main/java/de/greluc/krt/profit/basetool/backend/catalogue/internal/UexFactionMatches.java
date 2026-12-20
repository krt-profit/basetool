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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the UEX factions a faction reputation names (REQ-P4K-110): those whose normalised name
 * ({@link StarmapNames#normalise}) equals the reputation's English name, else those that equal the
 * name of a game faction rated by that reputation. UEX sends no faction code, so the name is the
 * only key.
 */
final class UexFactionMatches {

  /** Orders candidates by name, then by id. */
  static final Comparator<Faction> BY_NAME =
      Comparator.comparing(
              (Faction faction) -> Objects.requireNonNullElse(faction.getName(), ""),
              String.CASE_INSENSITIVE_ORDER)
          .thenComparing(Faction::getId);

  /** The UEX factions by normalised name. */
  private final Map<String, List<Faction>> byName = new HashMap<>();

  /**
   * Indexes the UEX factions by their normalised name.
   *
   * @param uexFactions every UEX faction
   */
  UexFactionMatches(@NotNull Collection<Faction> uexFactions) {
    for (Faction faction : uexFactions) {
      String key = StarmapNames.normalise(faction.getName());
      if (key != null) {
        byName.computeIfAbsent(key, _ -> new ArrayList<>()).add(faction);
      }
    }
  }

  /**
   * Tells whether a faction reputation carries a name the match can use.
   *
   * @param reputationName the reputation's English name, or {@code null}
   * @param gameFactionNames the English names of the game factions it rates
   * @return {@code true} when either names something
   */
  static boolean named(
      @Nullable String reputationName, @NotNull Collection<String> gameFactionNames) {
    return StarmapNames.normalise(reputationName) != null
        || gameFactionNames.stream().anyMatch(name -> StarmapNames.normalise(name) != null);
  }

  /**
   * Returns the UEX factions a faction reputation names.
   *
   * @param reputationName the reputation's English name, or {@code null}
   * @param gameFactionNames the English names of the game factions it rates
   * @return the factions of its own name, else those of its game factions' names, in name order;
   *     one links, several are ambiguous
   */
  @NotNull
  @Unmodifiable
  List<Faction> candidates(
      @Nullable String reputationName, @NotNull Collection<String> gameFactionNames) {
    List<Faction> own = lookup(reputationName);
    if (!own.isEmpty()) {
      return own.stream().sorted(BY_NAME).toList();
    }
    Map<UUID, Faction> viaGameFactions = new LinkedHashMap<>();
    for (String name : gameFactionNames) {
      lookup(name).forEach(faction -> viaGameFactions.putIfAbsent(faction.getId(), faction));
    }
    return viaGameFactions.values().stream().sorted(BY_NAME).toList();
  }

  /**
   * Returns the UEX factions of one name.
   *
   * @param name the name, or {@code null}
   * @return the factions whose normalised name equals it, empty for none
   */
  @NotNull
  @Unmodifiable
  private List<Faction> lookup(@Nullable String name) {
    String key = StarmapNames.normalise(name);
    return key == null ? List.of() : List.copyOf(byName.getOrDefault(key, List.of()));
  }
}
