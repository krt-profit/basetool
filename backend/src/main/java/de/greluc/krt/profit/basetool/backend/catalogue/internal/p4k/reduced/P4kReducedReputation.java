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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationContextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationScopeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationStandingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStandingRule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the reputation records (REQ-P4K-089): {@code definitions.reputationStandings}, {@code
 * definitions.reputationScopes}, {@code definitions.reputationContexts} and {@code
 * definitions.factionReputations}, and from {@code projections.contracts} the scopes released
 * contracts grant each faction's reputation in. Display names and perk texts are game-text ids
 * resolved once every text table is read.
 */
final class P4kReducedReputation {

  /** The standings. */
  static final String STANDINGS = "definitions.reputationStandings";

  /** The scopes with their ladders. */
  static final String SCOPES = "definitions.reputationScopes";

  /** The contexts. */
  static final String CONTEXTS = "definitions.reputationContexts";

  /** The faction reputations. */
  static final String FACTIONS = "definitions.factionReputations";

  /** The contracts, read for the reputation they grant. */
  static final String CONTRACTS = "projections.contracts";

  /** The datasets this part holds whole. */
  static final Set<String> PATHS = Set.of(STANDINGS, SCOPES, CONTEXTS, FACTIONS);

  /** The field of a contract listing the reputation it grants. */
  private static final String REPUTATION_GAINS = "reputationGains";

  /** The fields of a contract that keep it from a released build when one of them is set. */
  private static final Set<String> UNRELEASED_FLAGS =
      Set.of("notForRelease", "workInProgress", "handlerNotForRelease", "handlerWorkInProgress");

  /** The datasets this part reads in part, with the fields of a row it keeps. */
  static final Map<String, Set<String>> KEPT_FIELDS =
      Map.of(
          CONTRACTS,
          Stream.concat(UNRELEASED_FLAGS.stream(), Stream.of(REPUTATION_GAINS))
              .collect(Collectors.toUnmodifiableSet()));

  /** The field naming a record's display name. */
  private static final String DISPLAY_NAME = "displayName";

  /** The field naming the scope a context entry or a standing rule points at. */
  private static final String SCOPE = "scope";

  private final List<Function<P4kReducedTexts, P4kReputationStandingDto>> standings =
      new ArrayList<>();
  private final List<Function<P4kReducedTexts, P4kReputationScopeDto>> scopes = new ArrayList<>();
  private final List<P4kReputationContextDto> contexts = new ArrayList<>();
  private final List<Function<P4kReducedTexts, P4kFactionReputationDto>> factions =
      new ArrayList<>();

  /** The scope GUIDs released contracts grant reputation in, by faction reputation GUID. */
  private final Map<String, NavigableSet<String>> earnedScopes = new HashMap<>();

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS} or of {@link #KEPT_FIELDS}
   * @param row the row; a row of {@link #KEPT_FIELDS} holds the kept fields only
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case STANDINGS -> standings.add(standing(row));
      case SCOPES -> scopes.add(scope(row));
      case CONTEXTS -> contexts.add(context(row));
      case FACTIONS -> factions.add(faction(row));
      case CONTRACTS -> earn(row);
      default -> throw new IllegalArgumentException("Not a reputation dataset: " + path);
    }
  }

  /**
   * Builds the reputation records, each kind in the order of its dataset.
   *
   * @param texts the text tables
   * @param perkLists the perk lists
   * @param gameFactions the factions
   * @return the reputation records
   */
  @NotNull
  P4kReputationCatalogue build(
      @NotNull P4kReducedTexts texts,
      @NotNull List<P4kReputationPerkListDto> perkLists,
      @NotNull List<P4kGameFactionDto> gameFactions) {
    return new P4kReputationCatalogue(
        standings.stream().map(standing -> standing.apply(texts)).toList(),
        scopes.stream().map(scope -> scope.apply(texts)).toList(),
        contexts,
        perkLists,
        factions.stream().map(faction -> faction.apply(texts)).toList(),
        gameFactions);
  }

  /**
   * Reads a standing row.
   *
   * @param row the row
   * @return the standing, once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kReputationStandingDto> standing(
      @NotNull JsonNode row) {
    String guid = guid(row);
    String className = className(row);
    String recordPath = recordPath(row);
    String recordName = P4kReducedCells.text(row.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    P4kSourced<String> perkId = P4kReducedCells.sourcedText(row.get("perkDescription"));
    Long minReputation = P4kReducedCells.whole(row.get("minReputation"));
    Boolean gated = P4kReducedCells.bool(row.get("gated"));
    Long driftReputation = P4kReducedCells.whole(row.get("driftReputation"));
    Double driftTimeHours = P4kReducedCells.number(row.get("driftTimeHours"));
    return texts ->
        new P4kReputationStandingDto(
            guid,
            className,
            recordPath,
            recordName,
            texts.resolve(nameId),
            texts.resolve(perkId),
            minReputation,
            gated,
            driftReputation,
            driftTimeHours);
  }

  /**
   * Reads a scope row with its ladder.
   *
   * @param row the row
   * @return the scope, once the texts are known
   */
  @NotNull
  private static Function<P4kReducedTexts, P4kReputationScopeDto> scope(@NotNull JsonNode row) {
    String guid = guid(row);
    String className = className(row);
    String recordPath = recordPath(row);
    String scopeName = P4kReducedCells.text(row.get("scopeName"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    JsonNode map = row.get("standingMap");
    Long initial = P4kReducedCells.whole(P4kReducedCells.child(map, "initialReputation"));
    Long ceiling = P4kReducedCells.whole(P4kReducedCells.child(map, "reputationCeiling"));
    List<String> standingGuids = P4kReducedCells.links(P4kReducedCells.child(map, "standings"));
    return texts ->
        new P4kReputationScopeDto(
            guid,
            className,
            recordPath,
            scopeName,
            texts.resolve(nameId),
            initial,
            ceiling,
            standingGuids);
  }

  /**
   * Reads a context row.
   *
   * @param row the row
   * @return the context
   */
  @NotNull
  private static P4kReputationContextDto context(@NotNull JsonNode row) {
    List<String> scopeGuids = null;
    if (P4kReducedCells.value(row.get("scopeContextList")).isArray()) {
      scopeGuids = new ArrayList<>();
      for (JsonNode entry : P4kReducedCells.list(row.get("scopeContextList"))) {
        scopeGuids.add(P4kReducedCells.link(entry.get(SCOPE)));
      }
    }
    return new P4kReputationContextDto(
        guid(row),
        className(row),
        recordPath(row),
        P4kReducedCells.text(row.get("sortOrderScope")),
        P4kReducedCells.link(P4kReducedCells.child(row.get("primaryScopeContext"), SCOPE)),
        scopeGuids);
  }

  /**
   * Records the scopes a contract grants reputation in, when the contract belongs to a released
   * build; a gain without a faction or a scope is left out.
   *
   * @param row the contract's kept fields
   */
  private void earn(@NotNull JsonNode row) {
    for (String flag : UNRELEASED_FLAGS) {
      if (Boolean.TRUE.equals(P4kReducedCells.bool(row.get(flag)))) {
        return;
      }
    }
    for (JsonNode gain : P4kReducedCells.list(row.get(REPUTATION_GAINS))) {
      String faction = P4kReducedCells.text(gain.get("factionReputationGuid"));
      String scope = P4kReducedCells.text(gain.get("scopeGuid"));
      if (faction != null && scope != null) {
        earnedScopes.computeIfAbsent(faction, _ -> new TreeSet<>()).add(scope);
      }
    }
  }

  /**
   * Reads a faction reputation row; its earned scopes are read when the faction is built, after
   * every contract.
   *
   * @param row the row
   * @return the faction reputation, once the texts are known
   */
  @NotNull
  private Function<P4kReducedTexts, P4kFactionReputationDto> faction(@NotNull JsonNode row) {
    String guid = guid(row);
    String className = className(row);
    String recordPath = recordPath(row);
    String recordName = P4kReducedCells.text(row.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    Boolean lawful = P4kReducedCells.bool(row.get("lawful"));
    Boolean npc = P4kReducedCells.bool(row.get("isNpc"));
    String contextGuid = P4kReducedCells.link(row.get("reputationContextPropertiesUi"));
    List<String> allies = P4kReducedCells.links(row.get("allies"));
    List<String> enemies = P4kReducedCells.links(row.get("enemies"));
    P4kStandingRule hostility = rule(row.get("hostilityParams"));
    P4kStandingRule allied = rule(row.get("alliedParams"));
    List<String> perkLists = P4kReducedCells.links(row.get("perkReputationRewardList"));
    return texts ->
        new P4kFactionReputationDto(
            guid,
            className,
            recordPath,
            recordName,
            texts.resolve(nameId),
            lawful,
            npc,
            contextGuid,
            allies,
            enemies,
            hostility,
            allied,
            guid == null
                ? List.of()
                : List.copyOf(earnedScopes.getOrDefault(guid, Collections.emptyNavigableSet())),
            perkLists);
  }

  /**
   * Reads a standing rule of a faction reputation.
   *
   * @param node the rule's cell, or {@code null}
   * @return the rule, {@link P4kStandingRule#NONE} when the record states none
   */
  @NotNull
  private static P4kStandingRule rule(@Nullable JsonNode node) {
    JsonNode rule = P4kReducedCells.value(node);
    if (!rule.isObject()) {
      return P4kStandingRule.NONE;
    }
    return new P4kStandingRule(
        P4kReducedCells.text(rule.get("sourceType")),
        P4kReducedCells.link(rule.get(SCOPE)),
        P4kReducedCells.link(rule.get("standing")));
  }

  /**
   * Reads a row's GUID.
   *
   * @param row the row
   * @return the GUID text, or {@code null}
   */
  @Nullable
  private static String guid(@NotNull JsonNode row) {
    return P4kReducedCells.text(row.get("guid"));
  }

  /**
   * Reads a row's Record name.
   *
   * @param row the row
   * @return the class name, or {@code null}
   */
  @Nullable
  private static String className(@NotNull JsonNode row) {
    return P4kReducedCells.text(row.get("className"));
  }

  /**
   * Reads a row's record path.
   *
   * @param row the row
   * @return the record path, or {@code null}
   */
  @Nullable
  private static String recordPath(@NotNull JsonNode row) {
    return P4kReducedCells.text(row.get("recordPath"));
  }
}
