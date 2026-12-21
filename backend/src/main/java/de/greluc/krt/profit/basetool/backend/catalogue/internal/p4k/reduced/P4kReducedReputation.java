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
 * contracts grant each faction's reputation in. Each value keeps its origin (REQ-P4K-114). Display
 * names and perk texts are game-text ids resolved once every text table is read.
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

  /** The map of a contract row that states the markers of its plain fields. */
  private static final String FIELD_ORIGINS = "fieldOrigins";

  /** The fields of a contract that keep it from a released build when one of them is set. */
  private static final Set<String> UNRELEASED_FLAGS =
      Set.of("notForRelease", "workInProgress", "handlerNotForRelease", "handlerWorkInProgress");

  /** The datasets this part reads in part, with the fields of a row it keeps. */
  static final Map<String, Set<String>> KEPT_FIELDS =
      Map.of(
          CONTRACTS,
          Stream.concat(UNRELEASED_FLAGS.stream(), Stream.of(REPUTATION_GAINS, FIELD_ORIGINS))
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
   * The strictest origin of every gain naming a faction reputation and of its contract's release
   * flags, by faction reputation GUID.
   */
  private final Map<String, P4kValueOrigin> earnedOrigins = new HashMap<>();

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
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> recordName = P4kReducedCells.sourcedText(row.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    P4kSourced<String> perkId = P4kReducedCells.sourcedText(row.get("perkDescription"));
    P4kSourced<Long> minReputation = P4kReducedCells.sourcedWhole(row.get("minReputation"));
    P4kSourced<Boolean> gated = P4kReducedCells.sourcedBool(row.get("gated"));
    P4kSourced<Long> driftReputation = P4kReducedCells.sourcedWhole(row.get("driftReputation"));
    P4kSourced<Double> driftTimeHours = P4kReducedCells.sourcedNumber(row.get("driftTimeHours"));
    return texts ->
        new P4kReputationStandingDto(
            guid,
            className,
            recordPath,
            identityOrigin,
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
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> scopeName = P4kReducedCells.sourcedText(row.get("scopeName"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    JsonNode map = row.get("standingMap");
    P4kSourced<Long> initial =
        within(map, P4kReducedCells.sourcedWhole(P4kReducedCells.child(map, "initialReputation")));
    P4kSourced<Long> ceiling =
        within(map, P4kReducedCells.sourcedWhole(P4kReducedCells.child(map, "reputationCeiling")));
    JsonNode ladder = P4kReducedCells.child(map, "standings");
    List<String> standingGuids = P4kReducedCells.links(ladder);
    P4kValueOrigin standingsOrigin =
        P4kReducedCells.origin(map).and(P4kReducedCells.strictest(ladder));
    return texts ->
        new P4kReputationScopeDto(
            guid,
            className,
            recordPath,
            identityOrigin,
            scopeName,
            texts.resolve(nameId),
            initial,
            ceiling,
            standingGuids,
            standingsOrigin);
  }

  /**
   * Reads a context row.
   *
   * @param row the row
   * @return the context
   */
  @NotNull
  private static P4kReputationContextDto context(@NotNull JsonNode row) {
    JsonNode scopeList = row.get("scopeContextList");
    List<String> scopeGuids = null;
    if (P4kReducedCells.value(scopeList).isArray()) {
      scopeGuids = new ArrayList<>();
      for (JsonNode entry : P4kReducedCells.list(scopeList)) {
        scopeGuids.add(P4kReducedCells.link(entry.get(SCOPE)));
      }
    }
    JsonNode primary = row.get("primaryScopeContext");
    return new P4kReputationContextDto(
        guid(row),
        className(row),
        recordPath(row),
        P4kReducedCells.identityOrigin(row),
        P4kReducedCells.sourcedText(row.get("sortOrderScope")),
        P4kSourced.of(
            P4kReducedCells.link(P4kReducedCells.child(primary, SCOPE)),
            P4kReducedCells.strictest(primary)),
        scopeGuids,
        P4kReducedCells.strictest(scopeList));
  }

  /**
   * Records the scopes a contract grants reputation in, when the contract belongs to a released
   * build; a gain without a faction or a scope is left out. Every gain naming a faction, released
   * or not, adds its origin and that of the contract's release flags to the faction's earned-scope
   * origin.
   *
   * @param row the contract's kept fields
   */
  private void earn(@NotNull JsonNode row) {
    boolean released = true;
    P4kValueOrigin flagsOrigin = P4kValueOrigin.UNENCRYPTED;
    for (String flag : UNRELEASED_FLAGS) {
      released &= !Boolean.TRUE.equals(P4kReducedCells.bool(row.get(flag)));
      flagsOrigin = flagsOrigin.and(flagOrigin(row, flag));
    }
    JsonNode gains = row.get(REPUTATION_GAINS);
    P4kValueOrigin listOrigin = P4kReducedCells.origin(gains).and(flagsOrigin);
    for (JsonNode cell : P4kReducedCells.elements(gains)) {
      JsonNode gain = P4kReducedCells.value(cell);
      String faction = P4kReducedCells.text(gain.get("factionReputationGuid"));
      String scope = P4kReducedCells.text(gain.get("scopeGuid"));
      if (faction == null) {
        continue;
      }
      earnedOrigins.merge(
          faction, listOrigin.and(P4kReducedCells.strictest(cell)), P4kValueOrigin::and);
      if (released && scope != null) {
        earnedScopes.computeIfAbsent(faction, _ -> new TreeSet<>()).add(scope);
      }
    }
  }

  /**
   * Reads the origin of a contract's release flag: the marker of its cell, or the entry the row's
   * field origins state for the plain field.
   *
   * @param row the contract's kept fields
   * @param flag the flag's field name
   * @return {@link P4kValueOrigin#UNENCRYPTED} when either form states an unencrypted source
   */
  @NotNull
  private static P4kValueOrigin flagOrigin(@NotNull JsonNode row, @NotNull String flag) {
    P4kValueOrigin cell = P4kReducedCells.origin(row.get(flag));
    return cell == P4kValueOrigin.UNENCRYPTED ? cell : P4kReducedCells.fieldOrigin(row, "/" + flag);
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
    P4kValueOrigin identityOrigin = P4kReducedCells.identityOrigin(row);
    P4kSourced<String> recordName = P4kReducedCells.sourcedText(row.get("name"));
    P4kSourced<String> nameId = P4kReducedCells.sourcedText(row.get(DISPLAY_NAME));
    P4kSourced<Boolean> lawful = P4kReducedCells.sourcedBool(row.get("lawful"));
    P4kSourced<Boolean> npc = P4kReducedCells.sourcedBool(row.get("isNpc"));
    P4kSourced<String> contextGuid =
        P4kReducedCells.sourcedLink(row.get("reputationContextPropertiesUi"));
    JsonNode alliesNode = row.get("allies");
    List<String> allies = P4kReducedCells.links(alliesNode);
    P4kValueOrigin alliesOrigin = P4kReducedCells.strictest(alliesNode);
    JsonNode enemiesNode = row.get("enemies");
    List<String> enemies = P4kReducedCells.links(enemiesNode);
    P4kValueOrigin enemiesOrigin = P4kReducedCells.strictest(enemiesNode);
    JsonNode hostilityNode = row.get("hostilityParams");
    P4kStandingRule hostility = rule(hostilityNode);
    P4kValueOrigin hostilityOrigin = P4kReducedCells.strictest(hostilityNode);
    JsonNode alliedNode = row.get("alliedParams");
    P4kStandingRule allied = rule(alliedNode);
    P4kValueOrigin alliedOrigin = P4kReducedCells.strictest(alliedNode);
    JsonNode perkListsNode = row.get("perkReputationRewardList");
    List<String> perkLists = P4kReducedCells.links(perkListsNode);
    P4kValueOrigin perkListsOrigin = P4kReducedCells.strictest(perkListsNode);
    return texts ->
        new P4kFactionReputationDto(
            guid,
            className,
            recordPath,
            identityOrigin,
            recordName,
            texts.resolve(nameId),
            lawful,
            npc,
            contextGuid,
            allies,
            alliesOrigin,
            enemies,
            enemiesOrigin,
            hostility,
            hostilityOrigin,
            allied,
            alliedOrigin,
            guid == null
                ? List.of()
                : List.copyOf(earnedScopes.getOrDefault(guid, Collections.emptyNavigableSet())),
            guid == null
                ? P4kValueOrigin.ENCRYPTED
                : earnedOrigins.getOrDefault(guid, P4kValueOrigin.ENCRYPTED),
            perkLists,
            perkListsOrigin);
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
   * Narrows a nested value's origin by the marker of the cell that holds it.
   *
   * @param parent the enclosing cell, or {@code null}
   * @param value the nested value with its own origin
   * @param <T> the value type
   * @return the value with the stricter of both origins
   */
  @NotNull
  private static <T> P4kSourced<T> within(@Nullable JsonNode parent, @NotNull P4kSourced<T> value) {
    return P4kSourced.of(value.value(), P4kReducedCells.origin(parent).and(value.origin()));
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
