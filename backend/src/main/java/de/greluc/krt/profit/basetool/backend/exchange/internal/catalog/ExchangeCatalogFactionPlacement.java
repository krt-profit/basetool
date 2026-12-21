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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionFacts;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of a P4K faction reputation, reputation scope, reputation standing or game
 * faction record in a faction's row (REQ-CATX-015): a value at its field below the record's place
 * in the row, a list entry at its list with its index; in the public variant only while the row
 * delivers that field. A game text and any other path are not placed.
 *
 * @param base the JSON Pointer of the record's place in the row, empty for the faction itself
 * @param values the row field of each placed single-value path
 * @param lists the row field of each placed list path, corrected one entry at a time
 * @param attested the attested value behind each row field, the first segment of its pointer
 * @param publicOnly whether a field is delivered only when its value is attested as unencrypted
 */
record ExchangeCatalogFactionPlacement(
    @NotNull String base,
    @NotNull @Unmodifiable Map<String, String> values,
    @NotNull @Unmodifiable Map<String, String> lists,
    @NotNull @Unmodifiable Map<String, CatalogueAttested<?>> attested,
    boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** The faction's own values, each placed at the field of the same name. */
  private static final Set<String> FACTION_FIELDS =
      Set.of(
          "className",
          "recordName",
          "lawful",
          "npc",
          "contextGuid",
          "hostility.sourceType",
          "hostility.scopeGuid",
          "hostility.standingGuid",
          "allied.sourceType",
          "allied.scopeGuid",
          "allied.standingGuid");

  /** A scope's own values. */
  private static final Set<String> SCOPE_FIELDS =
      Set.of("className", "scopeName", "initialReputation", "reputationCeiling");

  /** A standing's own values. */
  private static final Set<String> STANDING_FIELDS =
      Set.of(
          "className", "recordName", "minReputation", "gated", "driftReputation", "driftTimeHours");

  /** A game faction's own values. */
  private static final Set<String> GAME_FACTION_FIELDS =
      Set.of(
          "className",
          "factionType",
          "defaultReaction",
          "ableToArrest",
          "policesLawfulTrespass",
          "policesCriminality",
          "noLegalRights");

  /**
   * Places the corrections of the faction reputation record.
   *
   * @param faction the faction
   * @param publicOnly whether the row is the public variant
   * @return the placement
   */
  @NotNull
  static ExchangeCatalogFactionPlacement faction(
      @NotNull CatalogueFactionFacts faction, boolean publicOnly) {
    return new ExchangeCatalogFactionPlacement(
        "",
        same(FACTION_FIELDS),
        Map.of(
            "allyGuids", "allies",
            "enemyGuids", "enemies",
            "earnedScopeGuids", "earnedScopeGuids"),
        Map.ofEntries(
            Map.entry("className", faction.className()),
            Map.entry("recordName", faction.recordName()),
            Map.entry("lawful", faction.lawful()),
            Map.entry("npc", faction.npc()),
            Map.entry("contextGuid", faction.contextGuid()),
            Map.entry("hostility", faction.hostility()),
            Map.entry("allied", faction.allied()),
            Map.entry("allies", faction.allies()),
            Map.entry("enemies", faction.enemies()),
            Map.entry("earnedScopeGuids", faction.earnedScopeGuids())),
        publicOnly);
  }

  /**
   * Places the corrections of a scope record at the row's entry for the scope.
   *
   * @param position the scope's position in the row
   * @param scope the scope
   * @param publicOnly whether the row is the public variant
   * @return the placement
   */
  @NotNull
  static ExchangeCatalogFactionPlacement scope(
      int position, @NotNull CatalogueFactionFacts.Scope scope, boolean publicOnly) {
    return new ExchangeCatalogFactionPlacement(
        "/scopes/" + position,
        same(SCOPE_FIELDS),
        Map.of("standingGuids", "standings"),
        Map.of(
            "className", scope.className(),
            "scopeName", scope.scopeName(),
            "initialReputation", scope.initialReputation(),
            "reputationCeiling", scope.reputationCeiling(),
            "standings", scope.standings()),
        publicOnly);
  }

  /**
   * Places the corrections of a standing record at the row's entry for the standing.
   *
   * @param scope the scope's position in the row
   * @param position the standing's position in the scope's ladder
   * @param standing the standing
   * @param publicOnly whether the row is the public variant
   * @return the placement
   */
  @NotNull
  static ExchangeCatalogFactionPlacement standing(
      int scope,
      int position,
      @NotNull CatalogueFactionFacts.Standing standing,
      boolean publicOnly) {
    return new ExchangeCatalogFactionPlacement(
        "/scopes/" + scope + "/standings/" + position,
        same(STANDING_FIELDS),
        Map.of(),
        Map.of(
            "className", standing.className(),
            "recordName", standing.recordName(),
            "minReputation", standing.minReputation(),
            "gated", standing.gated(),
            "driftReputation", standing.driftReputation(),
            "driftTimeHours", standing.driftTimeHours()),
        publicOnly);
  }

  /**
   * Places the corrections of a game faction record at the row's entry for the game faction.
   *
   * @param position the game faction's position in the row
   * @param faction the game faction
   * @param publicOnly whether the row is the public variant
   * @return the placement
   */
  @NotNull
  static ExchangeCatalogFactionPlacement gameFaction(
      int position, @NotNull CatalogueFactionFacts.GameFaction faction, boolean publicOnly) {
    return new ExchangeCatalogFactionPlacement(
        "/gameFactions/" + position,
        same(GAME_FACTION_FIELDS),
        Map.of("allyGuids", "allyGuids", "enemyGuids", "enemyGuids"),
        Map.ofEntries(
            Map.entry("className", faction.className()),
            Map.entry("factionType", faction.factionType()),
            Map.entry("defaultReaction", faction.defaultReaction()),
            Map.entry("ableToArrest", faction.ableToArrest()),
            Map.entry("policesLawfulTrespass", faction.policesLawfulTrespass()),
            Map.entry("policesCriminality", faction.policesCriminality()),
            Map.entry("noLegalRights", faction.noLegalRights()),
            Map.entry("allyGuids", faction.allyGuids()),
            Map.entry("enemyGuids", faction.enemyGuids())),
        publicOnly);
  }

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    String field =
        correction.index() == null
            ? values.get(correction.exportPath())
            : lists.get(correction.exportPath());
    if (field == null) {
      return null;
    }
    CatalogueAttested<?> value = attested.get(field.split("/", 2)[0]);
    return publicOnly && (value == null || !value.unencrypted()) ? null : base + "/" + field;
  }

  /**
   * Maps each p4kx path to the row field of the same name, a dot becoming a slash.
   *
   * @param paths the paths
   * @return the row fields by path
   */
  @NotNull
  private static Map<String, String> same(@NotNull Set<String> paths) {
    return paths.stream()
        .collect(Collectors.toUnmodifiableMap(Function.identity(), path -> path.replace('.', '/')));
  }
}
