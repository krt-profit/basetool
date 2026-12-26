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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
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

  /** The field linking a standing. */
  private static final String STANDING = "standing";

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

  /** Why the scopes of a faction reputation a gain names are not known, by its GUID. */
  private final Map<String, P4kGap> earnerGaps = new HashMap<>();

  /**
   * Why a gain or a contract's gains are not known, or {@code null} when each names its faction.
   */
  private @Nullable P4kGap gainsGap;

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
    P4kValueOrigin mapOrigin = P4kReducedCells.origin(map);
    P4kSourced<Long> initial =
        P4kReducedCells.sourcedIn(map, "initialReputation", P4kReducedCells::sourcedWhole)
            .and(mapOrigin);
    P4kSourced<Long> ceiling =
        P4kReducedCells.sourcedIn(map, "reputationCeiling", P4kReducedCells::sourcedWhole)
            .and(mapOrigin);
    P4kSourced<List<String>> standingGuids =
        P4kReducedCells.sourcedIn(map, "standings", P4kReducedLists::links).and(mapOrigin);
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
    JsonNode primary = row.get("primaryScopeContext");
    return new P4kReputationContextDto(
        guid(row),
        className(row),
        recordPath(row),
        P4kReducedCells.identityOrigin(row),
        P4kReducedCells.sourcedText(row.get("sortOrderScope")),
        P4kReducedCells.sourcedIn(primary, SCOPE, P4kReducedCells::sourcedLink)
            .and(P4kReducedCells.strictest(primary)),
        P4kReducedEntry.readList(row.get("scopeContextList"), entry -> entry.link(SCOPE)));
  }

  /**
   * Records the scopes a contract grants reputation in, when the contract belongs to a released
   * build; a gain the source gives no faction or no scope is left out. Every gain naming a faction,
   * released or not, adds its origin and that of the contract's release flags to the faction's
   * earned-scope origin. A gain that does not tell its faction and a contract that does not tell
   * its gains may belong to any faction, so no faction's earned scopes are known; a gain that does
   * not tell its scope or release leaves those of its faction unknown.
   *
   * @param row the contract's kept fields
   */
  private void earn(@NotNull JsonNode row) {
    boolean released = true;
    boolean releaseUnreadable = false;
    P4kValueOrigin flagsOrigin = P4kValueOrigin.UNENCRYPTED;
    for (String flag : UNRELEASED_FLAGS) {
      releaseUnreadable |= P4kReducedCells.isUnusable(row.get(flag), P4kReducedCells::bool);
      released &= !Boolean.TRUE.equals(P4kReducedCells.bool(row.get(flag)));
      flagsOrigin = flagsOrigin.and(flagOrigin(row, flag));
    }
    JsonNode gains = row.get(REPUTATION_GAINS);
    if (!P4kReducedCells.value(gains).isArray()) {
      gainsGap = worse(gainsGap, P4kReducedCells.gap(gains));
    }
    P4kValueOrigin listOrigin = P4kReducedCells.origin(gains).and(flagsOrigin);
    for (JsonNode cell : P4kReducedCells.elements(gains)) {
      JsonNode gain = P4kReducedCells.value(cell);
      P4kSourced<String> named =
          gain.isObject()
              ? P4kReducedCells.sourcedGuid(gain.get("factionReputationGuid"))
              : P4kSourced.missing(P4kGap.UNREADABLE);
      String faction = named.value();
      if (faction == null) {
        gainsGap = worse(gainsGap, named.gap());
        continue;
      }
      P4kSourced<String> granted = P4kReducedCells.sourcedGuid(gain.get("scopeGuid"));
      String scope = granted.value();
      P4kGap gap = worse(releaseUnreadable ? P4kGap.UNREADABLE : null, granted.gap());
      if (gap != null) {
        earnerGaps.merge(faction, gap, P4kReducedReputation::worse);
      }
      earnedOrigins.merge(
          faction, listOrigin.and(P4kReducedCells.strictest(cell)), P4kValueOrigin::and);
      if (released && scope != null) {
        earnedScopes.computeIfAbsent(faction, _ -> new TreeSet<>()).add(scope);
      }
    }
  }

  /**
   * Returns the gap that is reported of two.
   *
   * @param one a gap, or {@code null}
   * @param other another gap, or {@code null}
   * @return {@link P4kGap#UNREADABLE} when either is, else {@link P4kGap#UNKNOWN} when either is,
   *     else {@code null}
   */
  @Nullable
  private static P4kGap worse(@Nullable P4kGap one, @Nullable P4kGap other) {
    if (one == P4kGap.UNREADABLE || other == P4kGap.UNREADABLE) {
      return P4kGap.UNREADABLE;
    }
    return one == P4kGap.UNKNOWN || other == P4kGap.UNKNOWN ? P4kGap.UNKNOWN : null;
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
    P4kSourced<List<String>> allies = P4kReducedLists.links(row.get("allies"));
    P4kSourced<List<String>> enemies = P4kReducedLists.links(row.get("enemies"));
    P4kSourced<P4kStandingRule> hostility = rule(row.get("hostilityParams"));
    P4kSourced<P4kStandingRule> allied = rule(row.get("alliedParams"));
    P4kSourced<List<String>> perkLists = P4kReducedLists.links(row.get("perkReputationRewardList"));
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
            enemies,
            hostility,
            allied,
            earned(guid),
            perkLists);
  }

  /**
   * Returns the scopes released contracts grant a faction's reputation in; call it after every
   * contract.
   *
   * @param guid the GUID of the faction reputation, or {@code null}
   * @return the scope GUIDs in their order, an empty list when no gain names the faction; {@link
   *     P4kGap#UNREADABLE} when a gain that may name the faction cannot be read, {@link
   *     P4kGap#UNKNOWN} when one lacks a field
   */
  @NotNull
  private P4kSourced<List<String>> earned(@Nullable String guid) {
    P4kGap gap = worse(gainsGap, guid == null ? null : earnerGaps.get(guid));
    if (gap != null) {
      return P4kSourced.missing(gap);
    }
    return guid == null
        ? new P4kSourced<>(List.of(), P4kValueOrigin.ENCRYPTED)
        : new P4kSourced<>(
            List.copyOf(earnedScopes.getOrDefault(guid, Collections.emptyNavigableSet())),
            earnedOrigins.getOrDefault(guid, P4kValueOrigin.ENCRYPTED));
  }

  /**
   * Reads a standing rule of a faction reputation.
   *
   * @param node the rule's cell, or {@code null}
   * @return the rule with the strictest origin of its cells, {@link P4kStandingRule#NONE} when the
   *     source leaves it out; a draft of it when a cell of it cannot be used
   */
  @NotNull
  private static P4kSourced<P4kStandingRule> rule(@Nullable JsonNode node) {
    if (node == null || !P4kReducedCells.value(node).isObject()) {
      P4kGap gap = P4kReducedCells.gap(node);
      return gap == P4kGap.UNSTATED
          ? new P4kSourced<>(P4kStandingRule.NONE, P4kReducedCells.strictest(node))
          : P4kSourced.missing(gap);
    }
    P4kReducedEntry fields = P4kReducedEntry.of(node);
    P4kStandingRule read =
        new P4kStandingRule(fields.text("sourceType"), fields.link(SCOPE), fields.link(STANDING));
    return fields.asWhole(read, Map.of(SCOPE, "scopeGuid", STANDING, "standingGuid"));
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
