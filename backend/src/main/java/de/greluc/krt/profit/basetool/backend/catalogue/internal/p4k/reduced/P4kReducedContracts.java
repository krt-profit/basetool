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
import java.util.HashSet;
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

  /** The field holding the value of a layered value. */
  private static final String VALUE = "value";

  /** The field naming the layer of a layered value or a location link. */
  private static final String LEVEL = "level";

  /** The field naming a location link's mission variable. */
  private static final String VARIABLE = "variable";

  /** The field naming a location link's variable token. */
  private static final String TOKEN = "token";

  /** The component of a location link that has another name than its field. */
  private static final Map<String, String> LOCATION = Map.of(TOKEN, "placeholder");

  /** The pointer of the standing requirements' field origins. */
  private static final String STANDING_LIST_POINTER = "/standingRequirements";

  private final List<Function<Texts, P4kContractDto>> contracts = new ArrayList<>();
  private final Map<String, P4kSourced<String>> descriptions = new HashMap<>();
  private final Set<String> sources = new HashSet<>();

  /** The keys several contracts state, which leave open whose title a row is. */
  private final Set<String> repeated = new HashSet<>();

  /**
   * Takes one row of a dataset this part reads.
   *
   * @param path the dataset path, one of {@link #PATHS}
   * @param row the row's kept fields
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case CONTRACTS -> {
        String key = sourceKey(row.get("source")).value();
        if (key != null && !sources.add(key)) {
          repeated.add(key);
        }
        contracts.add(contract(row));
      }
      case MISSION_TITLES -> {
        String key = sourceKey(row.get("contract")).value();
        if (key != null) {
          descriptions.putIfAbsent(
              key,
              P4kReducedCells.sourcedIn(
                  row.get("description"), "key", P4kReducedCells::sourcedText));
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
    repeated.forEach(key -> descriptions.put(key, P4kSourced.missing(P4kGap.UNREADABLE)));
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
    P4kSourced<String> contractGuid = P4kReducedCells.sourcedText(guidCell);
    P4kSourced<String> subContractGuid = P4kReducedCells.sourcedText(subCell);
    String debugName = P4kReducedCells.text(row.get("debugName"));
    P4kValueOrigin identityOrigin =
        P4kReducedCells.origin(guidCell)
            .and(P4kReducedCells.origin(subCell))
            .and(P4kReducedCells.fieldOrigin(row, "/debugName"));
    P4kSourced<String> sourceKey = sourceKey(row.get("source"));
    P4kSourced<String> titleId = P4kReducedCells.sourcedText(row.get("title"));
    P4kSourced<String> missionTypeId = P4kReducedCells.sourcedText(row.get("missionType"));
    P4kSourced<String> contractorId = P4kReducedCells.sourcedText(row.get("contractor"));
    P4kContractDto.Factions factions = factions(row);
    P4kContractDto.Release release = release(row);
    P4kContractDto.Cooldowns cooldowns = cooldowns(row);
    P4kContractDto.Rules rules = rules(row);
    JsonNode offer = row.get("offeredAt");
    P4kSourced<List<PendingPlace>> offeredPlaces =
        P4kReducedCells.sourcedIn(offer, "locations", P4kReducedContracts::places);
    P4kSourced<List<String>> localityGuids =
        P4kReducedCells.sourcedIn(offer, "localityGuids", P4kReducedLists::guids);
    P4kSourced<Boolean> brokerFallback =
        P4kReducedCells.sourcedIn(offer, "brokerFallback", P4kReducedCells::sourcedBool);
    P4kSourced<List<PendingPlace>> pickupPlaces = places(row.get("pickupPlaces"));
    P4kSourced<List<BlueprintReward>> blueprintRewards =
        P4kReducedEntry.readList(row.get("blueprintRewards"), P4kReducedContracts::blueprintReward);
    P4kSourced<List<ReputationGain>> reputationGains = reputationGains(row.get("reputationGains"));
    P4kSourced<List<StandingRequirement>> standingRequirements = standingRequirements(row);
    P4kSourced<List<FixedReward>> fixedRewards = fixedRewards(row.get("fixedRewards"));
    P4kSourced<List<LocationQuery>> locationQueries =
        P4kReducedEntry.readList(
            row.get("locationQueries"), LOCATION, P4kReducedContracts::locationQuery);
    P4kSourced<List<LocationPrerequisite>> locationPrerequisites =
        P4kReducedEntry.readList(
            row.get("locationPrerequisites"), LOCATION, P4kReducedContracts::locationPrerequisite);
    P4kSourced<String> handler = fieldText(row, "handler");
    P4kSourced<String> generatorGuid = P4kReducedCells.sourcedText(row.get("generatorGuid"));
    P4kSourced<String> generatorPath = P4kReducedCells.sourcedText(row.get("generatorRecordPath"));
    P4kSourced<String> templateGuid = fieldText(row, "templateGuid");
    P4kSourced<String> brokerEntryGuid = P4kReducedCells.sourcedText(row.get("brokerEntryGuid"));
    P4kSourced<String> missionTypeGuid = P4kReducedCells.sourcedText(row.get("missionTypeGuid"));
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
            new P4kContractDto.Offer(localityGuids, texts.places(offeredPlaces), brokerFallback),
            texts.places(pickupPlaces),
            blueprintRewards,
            reputationGains,
            standingRequirements,
            fixedRewards,
            locationQueries,
            locationPrerequisites);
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
    P4kSourced<String> sub = P4kReducedCells.sourcedGuid(row.get("subContractGuid"));
    return sub.value() != null || sub.gap() == P4kGap.UNREADABLE
        ? sub.value()
        : P4kReducedCells.guid(row.get(GUID));
  }

  /**
   * Reads the factions of a contract; their GUIDs are plain values without a marker.
   *
   * @param row the contract row
   * @return the factions
   */
  @NotNull
  private static P4kContractDto.Factions factions(@NotNull JsonNode row) {
    JsonNode giver = row.get("giverFaction");
    return new P4kContractDto.Factions(
        guidIn(row.get("faction")),
        P4kReducedCells.sourcedIn(giver, "faction", P4kReducedContracts::guidIn),
        P4kReducedCells.sourcedIn(giver, "source", P4kReducedCells::sourcedText));
  }

  /**
   * Reads the GUID a faction object names.
   *
   * @param faction the object, or {@code null}
   * @return the GUID
   */
  @NotNull
  private static P4kSourced<String> guidIn(@Nullable JsonNode faction) {
    return P4kReducedCells.sourcedIn(faction, GUID, P4kReducedCells::sourcedText);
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
            P4kReducedCells.sourcedIn(
                row.get("maxPlayersPerInstance"), VALUE, P4kReducedCells::sourcedInteger),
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
    return new Layered<>(
        P4kReducedCells.sourcedIn(node, VALUE, P4kReducedCells::sourcedBool), layer(node));
  }

  /**
   * Reads the layer of a layered value.
   *
   * @param node the {@code {value, layer}} object, or {@code null}
   * @return the layer's name with its origin
   */
  @NotNull
  private static P4kSourced<String> layer(@Nullable JsonNode node) {
    return P4kReducedCells.sourcedIn(node, "layer", P4kReducedCells::sourcedText);
  }

  /**
   * Reads the places of a list, their names resolved later; a place's GUID and type are plain
   * values without a marker.
   *
   * @param node the list, or {@code null}
   * @return the places in the catalogue's order
   */
  @NotNull
  private static P4kSourced<List<PendingPlace>> places(@Nullable JsonNode node) {
    return P4kReducedEntry.readList(
        node,
        Map.of("place", "name"),
        place ->
            new PendingPlace(
                place.text("starmapObjectGuid"),
                place.text("objectType"),
                place.sourced("place", P4kReducedCells::sourcedText)));
  }

  /**
   * Reads a blueprint reward, plain values without a marker.
   *
   * @param reward the reward
   * @return the reward
   */
  @NotNull
  private static BlueprintReward blueprintReward(@NotNull P4kReducedEntry reward) {
    return new BlueprintReward(
        reward.text("poolGuid"), reward.text("source"), reward.number("chance"), UNMARKED);
  }

  /**
   * Reads the reputation gains, each with the strictest origin of its cells.
   *
   * @param node the gains' cell, or {@code null}
   * @return the gains in the catalogue's order
   */
  @NotNull
  private static P4kSourced<List<ReputationGain>> reputationGains(@Nullable JsonNode node) {
    P4kValueOrigin listOrigin = P4kReducedCells.origin(node);
    return P4kReducedEntry.readList(
        node,
        gain ->
            new ReputationGain(
                gain.text("factionReputationGuid"),
                gain.text("scopeGuid"),
                gain.whole("amount"),
                gain.strictest().and(listOrigin)));
  }

  /**
   * Reads the standing requirements, each with the strictest origin its field origins state.
   *
   * @param row the contract row
   * @return the requirements in the catalogue's order
   */
  @NotNull
  private static P4kSourced<List<StandingRequirement>> standingRequirements(@NotNull JsonNode row) {
    return P4kReducedCells.isFieldOriginUnreadable(row, STANDING_LIST_POINTER)
        ? P4kSourced.missing(P4kGap.UNREADABLE)
        : P4kReducedEntry.readList(
            row.get("standingRequirements"), entry -> standingRequirement(row, entry));
  }

  /**
   * Reads one standing requirement.
   *
   * @param row the contract row
   * @param entry the requirement
   * @return the requirement
   */
  @NotNull
  private static StandingRequirement standingRequirement(
      @NotNull JsonNode row, @NotNull P4kReducedEntry entry) {
    P4kValueOrigin origin = P4kReducedCells.fieldOrigin(row, STANDING_LIST_POINTER);
    for (String field :
        List.of(
            LEVEL,
            "exclude",
            "includePrerequisiteWhenSharing",
            "factionReputationGuid",
            "scopeGuid",
            "minStandingGuid",
            "maxStandingGuid")) {
      origin = origin.and(P4kReducedCells.fieldOrigin(row, standingPointer(entry, field)));
    }
    return new StandingRequirement(
        standingText(row, entry, LEVEL),
        standingValue(row, entry, "exclude", P4kReducedCells::sourcedBool),
        standingValue(row, entry, "includePrerequisiteWhenSharing", P4kReducedCells::sourcedBool),
        standingText(row, entry, "factionReputationGuid"),
        standingText(row, entry, "scopeGuid"),
        standingText(row, entry, "minStandingGuid"),
        standingText(row, entry, "maxStandingGuid"),
        origin);
  }

  @NotNull
  private static String standingPointer(@NotNull P4kReducedEntry entry, @NotNull String field) {
    return STANDING_LIST_POINTER + "/" + entry.place() + "/" + field;
  }

  @Nullable
  private static String standingText(
      @NotNull JsonNode row, @NotNull P4kReducedEntry entry, @NotNull String field) {
    return standingValue(row, entry, field, P4kReducedCells::sourcedText);
  }

  @Nullable
  private static <T> T standingValue(
      @NotNull JsonNode row,
      @NotNull P4kReducedEntry entry,
      @NotNull String field,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return entry
        .sourced(
            field,
            node ->
                P4kReducedCells.withFieldOrigin(
                    reader.apply(node), row, standingPointer(entry, field)))
        .value();
  }

  /**
   * Reads the fixed rewards, each with the strictest origin of its cells.
   *
   * @param node the rewards' cell, or {@code null}
   * @return the rewards in the catalogue's order
   */
  @NotNull
  private static P4kSourced<List<FixedReward>> fixedRewards(@Nullable JsonNode node) {
    P4kValueOrigin listOrigin = P4kReducedCells.origin(node);
    return P4kReducedEntry.readList(
        node,
        reward ->
            new FixedReward(
                reward.text("currency"),
                reward.whole("amount"),
                reward.whole("max"),
                reward.bool("plusBonuses"),
                reward.strictest().and(listOrigin)));
  }

  /**
   * Reads a location query, an opaque link, with the strictest origin of its cells; an entry
   * written as plain JSON has none and reads as encrypted.
   *
   * @param query the query
   * @return the query
   */
  @NotNull
  private static LocationQuery locationQuery(@NotNull P4kReducedEntry query) {
    return new LocationQuery(
        query.text(VARIABLE),
        query.text(TOKEN),
        query.text(LEVEL),
        query.text("queryGuid"),
        query.strictest());
  }

  /**
   * Reads a location prerequisite, an opaque link, with the strictest origin of its cells; an entry
   * written as plain JSON has none and reads as encrypted.
   *
   * @param prerequisite the prerequisite
   * @return the prerequisite
   */
  @NotNull
  private static LocationPrerequisite locationPrerequisite(@NotNull P4kReducedEntry prerequisite) {
    return new LocationPrerequisite(
        prerequisite.text(VARIABLE),
        prerequisite.text(TOKEN),
        prerequisite.text(LEVEL),
        prerequisite.text("locationLevelType"),
        prerequisite.strictest());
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
    return P4kReducedCells.sourcedField(row, field, P4kReducedCells::sourcedText);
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
    return P4kReducedCells.sourcedField(row, field, P4kReducedCells::sourcedBool);
  }

  /**
   * Builds the key a contract and its mission title share: the indices of its generator record,
   * handler, contract and sub contract.
   *
   * @param source the {@code source} or {@code contract} object, or {@code null}
   * @return the key; the object's gap when it holds none, {@link P4kGap#UNREADABLE} when an index
   *     cannot be read and {@link P4kGap#UNKNOWN} without a record index
   */
  @NotNull
  static P4kSourced<String> sourceKey(@Nullable JsonNode source) {
    if (source == null || !P4kReducedCells.value(source).isObject()) {
      return P4kSourced.missing(P4kReducedCells.gap(source));
    }
    P4kReducedEntry place = P4kReducedEntry.of(source);
    Long record = place.whole("recordIndex");
    String key =
        record
            + "/"
            + place.text("handlerIndex")
            + "/"
            + place.text("contractIndex")
            + "/"
            + place.text("subContractIndex");
    if (place.gap() == P4kGap.UNREADABLE) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    return record == null
        ? P4kSourced.missing(P4kGap.UNKNOWN)
        : new P4kSourced<>(key, place.strictest());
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
     * @param sourceKey the contract's key
     * @return the description, {@code null} when the mission titles name none and {@link
     *     P4kLocalisedText#unreadable} when the contract's key cannot be read
     */
    @Nullable
    P4kLocalisedText description(@NotNull P4kSourced<String> sourceKey) {
      return tables.resolve(
          sourceKey.value() == null
              ? sourceKey
              : descriptionIds.getOrDefault(sourceKey.value(), P4kSourced.absent()));
    }

    /**
     * Resolves the names of a list of places.
     *
     * @param places the places
     * @return the places; unreadable when the tables lack the name of one
     */
    @NotNull
    P4kSourced<List<P4kContractDto.Place>> places(@NotNull P4kSourced<List<PendingPlace>> places) {
      return P4kReducedTexts.whole(
          P4kSourced.mapEntries(places, this::place), Map.of("name", P4kContractDto.Place::name));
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
