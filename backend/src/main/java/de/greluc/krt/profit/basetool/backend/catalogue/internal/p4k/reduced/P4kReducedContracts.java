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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.BlueprintReward;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.FixedReward;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.Layered;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.LocationPrerequisite;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.LocationQuery;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.ReputationGain;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.StandingRequirement;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the contracts of {@code projections.contracts} with the description ids of {@code
 * projections.missionTitles} (REQ-P4K-109). A row is read into its values as it arrives and its
 * game texts are resolved once every text table is read. A plain value the catalogue states no
 * marker for keeps the origin {@link P4kValueOrigin#ENCRYPTED} (REQ-P4K-085).
 */
final class P4kReducedContracts {

  /** The contracts and sub contracts. */
  static final String CONTRACTS = P4kReducedReputation.CONTRACTS;

  /** The title and description of each contract. */
  static final String MISSION_TITLES = "projections.missionTitles";

  /** The datasets the contract kind is built from. */
  static final Set<String> PATHS = Set.of(CONTRACTS, MISSION_TITLES);

  /** The fields of a contract row this part keeps. */
  static final Set<String> CONTRACT_FIELDS =
      Set.of(
          "source",
          "fieldOrigins",
          "guid",
          "subContractGuid",
          "debugName",
          "handler",
          "generatorGuid",
          "generatorRecordPath",
          "templateGuid",
          "brokerEntryGuid",
          "missionTypeGuid",
          "title",
          "missionType",
          "contractor",
          "faction",
          "giverFaction",
          "minStandingGuid",
          "maxStandingGuid",
          "notForRelease",
          "workInProgress",
          "handlerNotForRelease",
          "handlerWorkInProgress",
          "hasPersonalCooldown",
          "personalCooldownTime",
          "personalCooldownTimeVariation",
          "abandonedCooldownTime",
          "abandonedCooldownTimeVariation",
          "cooldownLayer",
          "timeToComplete",
          "buyInAmount",
          "canBeShared",
          "illegal",
          "onceOnly",
          "maxPlayersPerInstance",
          "availableInPrison",
          "canReacceptAfterAbandoning",
          "canReacceptAfterFailing",
          "hideInMobiGlas",
          "offeredAt",
          "pickupPlaces",
          "blueprintRewards",
          "reputationGains",
          "standingRequirements",
          "fixedRewards",
          "locationQueries",
          "locationPrerequisites");

  /** The fields of a mission-title row this part keeps. */
  static final Set<String> MISSION_TITLE_FIELDS = Set.of("contract", "description");

  /** The datasets this part reads in part, with the fields of a row it keeps. */
  static final Map<String, Set<String>> KEPT_FIELDS =
      Map.of(CONTRACTS, CONTRACT_FIELDS, MISSION_TITLES, MISSION_TITLE_FIELDS);

  /** The origin of a plain value the catalogue states no marker for. */
  private static final P4kValueOrigin UNMARKED = P4kValueOrigin.ENCRYPTED;

  /** The field naming the GUID of a faction or a standing requirement's faction reputation. */
  private static final String GUID = "guid";

  /** The field naming the layer of a layered value or a location link. */
  private static final String LEVEL = "level";

  /** The field naming a location link's mission variable. */
  private static final String VARIABLE = "variable";

  /** The field naming a location link's variable token. */
  private static final String TOKEN = "token";

  /** The pointer prefix of a standing requirement's field origins. */
  private static final String STANDING_POINTER = "/standingRequirements/";

  private final List<Function<Texts, P4kContractDto>> contracts = new ArrayList<>();
  private final Map<String, P4kSourced<String>> descriptions = new HashMap<>();

  /**
   * Takes one row of a dataset this part reads.
   *
   * @param path the dataset path, one of {@link #PATHS}
   * @param row the row's kept fields
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case CONTRACTS -> contracts.add(contract(row));
      case MISSION_TITLES -> {
        String key = sourceKey(row.get("contract"));
        if (key != null) {
          descriptions.putIfAbsent(
              key,
              P4kReducedCells.sourcedText(P4kReducedCells.child(row.get("description"), "key")));
        }
      }
      default -> throw new IllegalArgumentException("Not a contract dataset: " + path);
    }
  }

  /**
   * Builds the contracts in the order of the dataset.
   *
   * @param texts the text tables
   * @return the contracts
   */
  @NotNull
  List<P4kContractDto> build(@NotNull P4kReducedTexts texts) {
    Texts resolved = new Texts(texts, descriptions);
    return contracts.stream().map(contract -> contract.apply(resolved)).toList();
  }

  /**
   * Reads one contract row; its texts are resolved later.
   *
   * @param row the row's kept fields
   * @return the contract once the texts are known
   */
  @NotNull
  private static Function<Texts, P4kContractDto> contract(@NotNull JsonNode row) {
    JsonNode guidCell = row.get(GUID);
    JsonNode subCell = row.get("subContractGuid");
    String guid = rowGuid(row);
    String contractGuid = P4kReducedCells.text(guidCell);
    String subContractGuid = P4kReducedCells.text(subCell);
    String debugName = P4kReducedCells.text(row.get("debugName"));
    P4kValueOrigin identityOrigin =
        P4kReducedCells.origin(guidCell)
            .and(P4kReducedCells.origin(subCell))
            .and(P4kReducedCells.fieldOrigin(row, "/debugName"));
    String sourceKey = sourceKey(row.get("source"));
    P4kSourced<String> titleId = P4kReducedCells.sourcedText(row.get("title"));
    P4kSourced<String> missionTypeId = P4kReducedCells.sourcedText(row.get("missionType"));
    P4kSourced<String> contractorId = P4kReducedCells.sourcedText(row.get("contractor"));
    P4kContractDto.Factions factions = factions(row);
    P4kContractDto.Release release = release(row);
    P4kContractDto.Cooldowns cooldowns = cooldowns(row);
    P4kContractDto.Rules rules = rules(row);
    List<PendingPlace> offeredPlaces =
        places(P4kReducedCells.field(row.get("offeredAt"), "locations"));
    List<String> localityGuids =
        P4kReducedCells.list(P4kReducedCells.field(row.get("offeredAt"), "localityGuids")).stream()
            .map(P4kReducedCells::text)
            .toList();
    P4kSourced<Boolean> brokerFallback =
        unmarked(
            P4kReducedCells.bool(P4kReducedCells.field(row.get("offeredAt"), "brokerFallback")));
    List<PendingPlace> pickupPlaces = places(row.get("pickupPlaces"));
    List<BlueprintReward> blueprintRewards = blueprintRewards(row.get("blueprintRewards"));
    List<ReputationGain> reputationGains = reputationGains(row.get("reputationGains"));
    List<StandingRequirement> standingRequirements = standingRequirements(row);
    List<FixedReward> fixedRewards = fixedRewards(row.get("fixedRewards"));
    List<LocationQuery> locationQueries = locationQueries(row.get("locationQueries"));
    List<LocationPrerequisite> locationPrerequisites =
        locationPrerequisites(row.get("locationPrerequisites"));
    P4kSourced<String> handler =
        P4kSourced.of(
            P4kReducedCells.text(row.get("handler")), P4kReducedCells.fieldOrigin(row, "/handler"));
    P4kSourced<String> generatorGuid = unmarked(P4kReducedCells.text(row.get("generatorGuid")));
    P4kSourced<String> generatorPath =
        unmarked(P4kReducedCells.text(row.get("generatorRecordPath")));
    P4kSourced<String> templateGuid =
        P4kSourced.of(
            P4kReducedCells.text(row.get("templateGuid")),
            P4kReducedCells.fieldOrigin(row, "/templateGuid"));
    P4kSourced<String> brokerEntryGuid = unmarked(P4kReducedCells.text(row.get("brokerEntryGuid")));
    P4kSourced<String> missionTypeGuid = unmarked(P4kReducedCells.text(row.get("missionTypeGuid")));
    P4kSourced<String> minStanding = fieldText(row, "minStandingGuid");
    P4kSourced<String> maxStanding = fieldText(row, "maxStandingGuid");
    P4kSourced<Double> timeToComplete = P4kReducedCells.sourcedNumber(row.get("timeToComplete"));
    P4kSourced<Long> buyIn = P4kReducedCells.sourcedWhole(row.get("buyInAmount"));
    return texts ->
        new P4kContractDto(
            guid,
            contractGuid,
            subContractGuid,
            debugName,
            identityOrigin,
            handler,
            generatorGuid,
            generatorPath,
            templateGuid,
            brokerEntryGuid,
            missionTypeGuid,
            texts.tables().resolve(titleId),
            texts.description(sourceKey),
            texts.tables().resolve(missionTypeId),
            texts.tables().resolve(contractorId),
            factions,
            minStanding,
            maxStanding,
            release,
            cooldowns,
            timeToComplete,
            buyIn,
            rules,
            new P4kContractDto.Offer(
                localityGuids, offeredPlaces.stream().map(texts::place).toList(), brokerFallback),
            pickupPlaces.stream().map(texts::place).toList(),
            blueprintRewards,
            reputationGains,
            standingRequirements,
            fixedRewards,
            locationQueries,
            locationPrerequisites);
  }

  /**
   * Reads the factions of a contract; their GUIDs are plain values without a marker.
   *
   * @param row the contract row
   * @return the factions
   */
  @NotNull
  private static P4kContractDto.Factions factions(@NotNull JsonNode row) {
    JsonNode giver = P4kReducedCells.value(row.get("giverFaction"));
    return new P4kContractDto.Factions(
        unmarked(P4kReducedCells.text(P4kReducedCells.field(row.get("faction"), GUID))),
        unmarked(
            P4kReducedCells.text(
                P4kReducedCells.field(P4kReducedCells.field(giver, "faction"), GUID))),
        unmarked(P4kReducedCells.text(P4kReducedCells.field(giver, "source"))));
  }

  /**
   * Reads the release flags with the origins the row's field origins state.
   *
   * @param row the contract row
   * @return the flags
   */
  @NotNull
  private static P4kContractDto.Release release(@NotNull JsonNode row) {
    return new P4kContractDto.Release(
        fieldBool(row, "notForRelease"),
        fieldBool(row, "workInProgress"),
        fieldBool(row, "handlerNotForRelease"),
        fieldBool(row, "handlerWorkInProgress"));
  }

  /**
   * Reads the cooldowns.
   *
   * @param row the contract row
   * @return the cooldowns
   */
  @NotNull
  private static P4kContractDto.Cooldowns cooldowns(@NotNull JsonNode row) {
    return new P4kContractDto.Cooldowns(
        P4kReducedCells.sourcedBool(row.get("hasPersonalCooldown")),
        P4kReducedCells.sourcedNumber(row.get("personalCooldownTime")),
        P4kReducedCells.sourcedNumber(row.get("personalCooldownTimeVariation")),
        P4kReducedCells.sourcedNumber(row.get("abandonedCooldownTime")),
        P4kReducedCells.sourcedNumber(row.get("abandonedCooldownTimeVariation")),
        P4kReducedCells.sourcedText(row.get("cooldownLayer")));
  }

  /**
   * Reads the layered rules.
   *
   * @param row the contract row
   * @return the rules
   */
  @NotNull
  private static P4kContractDto.Rules rules(@NotNull JsonNode row) {
    return new P4kContractDto.Rules(
        layeredBool(row.get("canBeShared")),
        layeredBool(row.get("illegal")),
        layeredBool(row.get("onceOnly")),
        new Layered<>(
            P4kReducedCells.sourcedInteger(child(row.get("maxPlayersPerInstance"), "value")),
            layer(row.get("maxPlayersPerInstance"))),
        layeredBool(row.get("availableInPrison")),
        layeredBool(row.get("canReacceptAfterAbandoning")),
        layeredBool(row.get("canReacceptAfterFailing")),
        layeredBool(row.get("hideInMobiGlas")));
  }

  /**
   * Reads a layered boolean, a {@code {value, layer}} object of two cells.
   *
   * @param node the object, or {@code null}
   * @return the value with its layer
   */
  @NotNull
  private static Layered<Boolean> layeredBool(@Nullable JsonNode node) {
    return new Layered<>(P4kReducedCells.sourcedBool(child(node, "value")), layer(node));
  }

  /**
   * Reads the layer of a layered value.
   *
   * @param node the {@code {value, layer}} object, or {@code null}
   * @return the layer's name with its origin
   */
  @NotNull
  private static P4kSourced<String> layer(@Nullable JsonNode node) {
    return P4kReducedCells.sourcedText(child(node, "layer"));
  }

  /**
   * Returns a field of a plain object as stored, so a cell inside it keeps its marker.
   *
   * @param node the object, or {@code null}
   * @param name the field name
   * @return the field, or {@code null} when the node is no object
   */
  @Nullable
  private static JsonNode child(@Nullable JsonNode node, @NotNull String name) {
    return node == null ? null : node.get(name);
  }

  /**
   * Reads the places of a list, their names resolved later; a place's GUID and type are plain
   * values without a marker.
   *
   * @param node the list, or {@code null}
   * @return the places in the catalogue's order
   */
  @NotNull
  private static List<PendingPlace> places(@Nullable JsonNode node) {
    return P4kReducedCells.list(node).stream()
        .map(place ->
            new PendingPlace(
                P4kReducedCells.text(place.get("starmapObjectGuid")),
                P4kReducedCells.text(place.get("objectType")),
                P4kReducedCells.sourcedText(place.get("place"))))
        .toList();
  }

  /**
   * Reads the blueprint rewards, plain values without a marker.
   *
   * @param node the list, or {@code null}
   * @return the rewards in the catalogue's order
   */
  @NotNull
  private static List<BlueprintReward> blueprintRewards(@Nullable JsonNode node) {
    return P4kReducedCells.list(node).stream()
        .map(reward ->
            new BlueprintReward(
                P4kReducedCells.text(reward.get("poolGuid")),
                P4kReducedCells.text(reward.get("source")),
                P4kReducedCells.number(reward.get("chance")),
                UNMARKED))
        .toList();
  }

  /**
   * Reads the reputation gains, each with the strictest origin of its cells.
   *
   * @param node the gains' cell, or {@code null}
   * @return the gains in the catalogue's order
   */
  @NotNull
  private static List<ReputationGain> reputationGains(@Nullable JsonNode node) {
    List<ReputationGain> gains = new ArrayList<>();
    for (JsonNode cell : P4kReducedCells.elements(node)) {
      JsonNode gain = P4kReducedCells.value(cell);
      gains.add(
          new ReputationGain(
              P4kReducedCells.text(gain.get("factionReputationGuid")),
              P4kReducedCells.text(gain.get("scopeGuid")),
              P4kReducedCells.whole(gain.get("amount")),
              P4kReducedCells.strictest(cell).and(P4kReducedCells.origin(node))));
    }
    return gains;
  }

  /**
   * Reads the standing requirements, each with the strictest origin its field origins state.
   *
   * @param row the contract row
   * @return the requirements in the catalogue's order
   */
  @NotNull
  private static List<StandingRequirement> standingRequirements(@NotNull JsonNode row) {
    List<JsonNode> entries = P4kReducedCells.list(row.get("standingRequirements"));
    List<StandingRequirement> requirements = new ArrayList<>(entries.size());
    for (int index = 0; index < entries.size(); index++) {
      JsonNode entry = entries.get(index);
      P4kValueOrigin origin = P4kReducedCells.fieldOrigin(row, "/standingRequirements");
      for (String field :
          List.of(
              LEVEL,
              "exclude",
              "includePrerequisiteWhenSharing",
              "factionReputationGuid",
              "scopeGuid",
              "minStandingGuid",
              "maxStandingGuid")) {
        origin =
            origin.and(P4kReducedCells.fieldOrigin(row, STANDING_POINTER + index + "/" + field));
      }
      requirements.add(
          new StandingRequirement(
              P4kReducedCells.text(entry.get(LEVEL)),
              P4kReducedCells.bool(entry.get("exclude")),
              P4kReducedCells.bool(entry.get("includePrerequisiteWhenSharing")),
              P4kReducedCells.text(entry.get("factionReputationGuid")),
              P4kReducedCells.text(entry.get("scopeGuid")),
              P4kReducedCells.text(entry.get("minStandingGuid")),
              P4kReducedCells.text(entry.get("maxStandingGuid")),
              origin));
    }
    return requirements;
  }

  /**
   * Reads the fixed rewards, each with the strictest origin of its cells.
   *
   * @param node the rewards' cell, or {@code null}
   * @return the rewards in the catalogue's order
   */
  @NotNull
  private static List<FixedReward> fixedRewards(@Nullable JsonNode node) {
    List<FixedReward> rewards = new ArrayList<>();
    for (JsonNode cell : P4kReducedCells.elements(node)) {
      JsonNode reward = P4kReducedCells.value(cell);
      rewards.add(
          new FixedReward(
              P4kReducedCells.text(reward.get("currency")),
              P4kReducedCells.whole(reward.get("amount")),
              P4kReducedCells.whole(reward.get("max")),
              P4kReducedCells.bool(reward.get("plusBonuses")),
              P4kReducedCells.strictest(cell).and(P4kReducedCells.origin(node))));
    }
    return rewards;
  }

  /**
   * Reads the location queries, opaque links, each with the strictest origin of its cells; an entry
   * written as plain JSON has none and reads as encrypted.
   *
   * @param node the list, or {@code null}
   * @return the queries in the catalogue's order
   */
  @NotNull
  private static List<LocationQuery> locationQueries(@Nullable JsonNode node) {
    return P4kReducedCells.elements(node).stream()
        .map(cell -> {
          JsonNode query = P4kReducedCells.value(cell);
          return new LocationQuery(
              P4kReducedCells.text(query.get(VARIABLE)),
              P4kReducedCells.text(query.get(TOKEN)),
              P4kReducedCells.text(query.get(LEVEL)),
              P4kReducedCells.text(query.get("queryGuid")),
              P4kReducedCells.strictest(cell));
        })
        .toList();
  }

  /**
   * Reads the location prerequisites, opaque links, each with the strictest origin of its cells; an
   * entry written as plain JSON has none and reads as encrypted.
   *
   * @param node the list, or {@code null}
   * @return the prerequisites in the catalogue's order
   */
  @NotNull
  private static List<LocationPrerequisite> locationPrerequisites(@Nullable JsonNode node) {
    return P4kReducedCells.elements(node).stream()
        .map(cell -> {
          JsonNode prerequisite = P4kReducedCells.value(cell);
          return new LocationPrerequisite(
              P4kReducedCells.text(prerequisite.get(VARIABLE)),
              P4kReducedCells.text(prerequisite.get(TOKEN)),
              P4kReducedCells.text(prerequisite.get(LEVEL)),
              P4kReducedCells.text(prerequisite.get("locationLevelType")),
              P4kReducedCells.strictest(cell));
        })
        .toList();
  }

  /**
   * Reads a plain text field with the origin the row's field origins state for it.
   *
   * @param row the contract row
   * @param field the field name
   * @return the text with its origin
   */
  @NotNull
  private static P4kSourced<String> fieldText(@NotNull JsonNode row, @NotNull String field) {
    return P4kSourced.of(
        P4kReducedCells.text(row.get(field)), P4kReducedCells.fieldOrigin(row, "/" + field));
  }

  /**
   * Reads a plain boolean field with the origin the row's field origins state for it.
   *
   * @param row the contract row
   * @param field the field name
   * @return the boolean with its origin
   */
  @NotNull
  private static P4kSourced<Boolean> fieldBool(@NotNull JsonNode row, @NotNull String field) {
    return P4kSourced.of(
        P4kReducedCells.bool(row.get(field)), P4kReducedCells.fieldOrigin(row, "/" + field));
  }

  /**
   * Pairs a plain value with the origin of a value the catalogue states no marker for.
   *
   * @param value the value, or {@code null}
   * @param <T> the value type
   * @return the value with the origin {@link #UNMARKED}
   */
  @NotNull
  private static <T> P4kSourced<T> unmarked(@Nullable T value) {
    return P4kSourced.of(value, UNMARKED);
  }

  /**
   * Reads the GUID a contract row is keyed by: the sub-contract GUID of a sub contract, the
   * contract GUID of any other row.
   *
   * @param row the contract row
   * @return the GUID, or {@code null} when it cannot be read, a sub-contract GUID that cannot be
   *     read included
   */
  @Nullable
  static String rowGuid(@NotNull JsonNode row) {
    JsonNode sub = row.get("subContractGuid");
    boolean isSubContract =
        P4kReducedCells.text(sub) != null || P4kReducedCells.gap(sub) == P4kGap.UNREADABLE;
    return P4kReducedCells.guid(isSubContract ? sub : row.get(GUID));
  }

  /**
   * Builds the key a contract and its mission title share: the indices of its generator record,
   * handler, contract and sub contract.
   *
   * @param source the {@code source} or {@code contract} object, or {@code null}
   * @return the key, or {@code null} when the object names no record index
   */
  @Nullable
  static String sourceKey(@Nullable JsonNode source) {
    JsonNode value = P4kReducedCells.value(source);
    Long record = P4kReducedCells.whole(value.get("recordIndex"));
    if (record == null) {
      return null;
    }
    return record
        + "/"
        + P4kReducedCells.text(value.get("handlerIndex"))
        + "/"
        + P4kReducedCells.text(value.get("contractIndex"))
        + "/"
        + P4kReducedCells.text(value.get("subContractIndex"));
  }

  /**
   * A place whose name is resolved once the text tables are read.
   *
   * @param starmapObjectGuid the starmap object's GUID
   * @param objectType the object's type
   * @param nameId the name's text id with its origin
   */
  private record PendingPlace(
      @Nullable String starmapObjectGuid,
      @Nullable String objectType,
      @NotNull P4kSourced<String> nameId) {}

  /**
   * The text tables and the description ids by contract key.
   *
   * @param tables the text tables
   * @param descriptionIds the description ids by {@link #sourceKey}
   */
  private record Texts(
      @NotNull P4kReducedTexts tables, @NotNull Map<String, P4kSourced<String>> descriptionIds) {

    /**
     * Resolves a contract's description.
     *
     * @param sourceKey the contract's key, or {@code null}
     * @return the description, or {@code null} when the mission titles name none
     */
    @Nullable
    P4kLocalisedText description(@Nullable String sourceKey) {
      P4kSourced<String> id = sourceKey == null ? null : descriptionIds.get(sourceKey);
      return id == null ? null : tables.resolve(id);
    }

    /**
     * Resolves a place's name; the place's origin is that of its unmarked GUID and type.
     *
     * @param place the place
     * @return the place
     */
    @NotNull
    P4kContractDto.Place place(@NotNull PendingPlace place) {
      return new P4kContractDto.Place(
          place.starmapObjectGuid(), place.objectType(), tables.resolve(place.nameId()), UNMARKED);
    }
  }
}
