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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places a correction of a P4K contract record in one variant of its row (REQ-CATX-015): a single
 * value at its field, a list entry's value at the row's entry for it, a locality at {@code
 * /offer/localityGuids} with its index. A game text and any other path are not placed.
 *
 * @param contract the contract
 * @param publicOnly whether a value or entry is delivered only when attested as unencrypted
 */
record ExchangeCatalogContractPlacement(
    @NotNull CatalogueContractFacts contract, boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** A list entry's field: group 1 the list, group 2 the entry's index, group 3 its field. */
  private static final Pattern ENTRY =
      Pattern.compile(
          "(pickupPlaces|offer\\.places|blueprintRewards|reputationGains|standingRequirements"
              + "|fixedRewards|locationQueries|locationPrerequisites)\\[(\\d{1,9})]\\.(\\w+)");

  /** The p4kx path of the offering localities. */
  private static final String LOCALITIES = "offer.localityGuids";

  /** The row field of each placed single-value path, with the value that decides it in public. */
  private static final Map<String, Field> FIELDS = fields();

  /** Each list's row pointer, its entries and their row field names by p4kx component. */
  private static final Map<String, Entries<?>> LISTS =
      Map.of(
          "pickupPlaces",
          new Entries<CatalogueContractFacts.Place>(
              "/pickupPlaces",
              CatalogueContractFacts::pickupPlaces,
              CatalogueContractFacts.Place::origin,
              Map.of("starmapObjectGuid", "starmapObjectGuid", "objectType", "objectType")),
          "offer.places",
          new Entries<CatalogueContractFacts.Place>(
              "/offer/places",
              CatalogueContractFacts::offerPlaces,
              CatalogueContractFacts.Place::origin,
              Map.of("starmapObjectGuid", "starmapObjectGuid", "objectType", "objectType")),
          "blueprintRewards",
          new Entries<CatalogueContractFacts.BlueprintReward>(
              "/blueprintRewards",
              CatalogueContractFacts::blueprintRewards,
              CatalogueContractFacts.BlueprintReward::origin,
              Map.of("poolGuid", "poolGuid", "source", "source", "chance", "chance")),
          "reputationGains",
          new Entries<CatalogueContractFacts.ReputationGain>(
              "/reputationGains",
              CatalogueContractFacts::reputationGains,
              CatalogueContractFacts.ReputationGain::origin,
              Map.of(
                  "factionReputationGuid",
                  "factionGuid",
                  "scopeGuid",
                  "scopeGuid",
                  "amount",
                  "amount")),
          "standingRequirements",
          new Entries<CatalogueContractFacts.StandingRequirement>(
              "/standingRequirements",
              CatalogueContractFacts::standingRequirements,
              CatalogueContractFacts.StandingRequirement::origin,
              Map.of(
                  "level", "level",
                  "exclude", "exclude",
                  "includePrerequisiteWhenSharing", "includePrerequisiteWhenSharing",
                  "factionReputationGuid", "factionGuid",
                  "scopeGuid", "scopeGuid",
                  "minStandingGuid", "minStandingGuid",
                  "maxStandingGuid", "maxStandingGuid")),
          "fixedRewards",
          new Entries<CatalogueContractFacts.FixedReward>(
              "/fixedRewards",
              CatalogueContractFacts::fixedRewards,
              CatalogueContractFacts.FixedReward::origin,
              Map.of(
                  "currency",
                  "currency",
                  "amount",
                  "amount",
                  "max",
                  "maxAmount",
                  "plusBonuses",
                  "plusBonuses")),
          "locationQueries",
          new Entries<CatalogueContractFacts.LocationQuery>(
              "/locationQueries",
              CatalogueContractFacts::locationQueries,
              CatalogueContractFacts.LocationQuery::origin,
              Map.of(
                  "variable",
                  "variable",
                  "token",
                  "placeholder",
                  "level",
                  "level",
                  "queryGuid",
                  "queryGuid")),
          "locationPrerequisites",
          new Entries<CatalogueContractFacts.LocationPrerequisite>(
              "/locationPrerequisites",
              CatalogueContractFacts::locationPrerequisites,
              CatalogueContractFacts.LocationPrerequisite::origin,
              Map.of(
                  "variable",
                  "variable",
                  "token",
                  "placeholder",
                  "level",
                  "level",
                  "locationLevelType",
                  "locationLevelType")));

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    String path = correction.placementPath();
    if (LOCALITIES.equals(path)) {
      return publicOnly || correction.index() == null ? null : "/offer/localityGuids";
    }
    if (correction.index() != null) {
      return null;
    }
    Field field = FIELDS.get(path);
    if (field != null) {
      return !publicOnly || field.value().apply(contract).unencrypted() ? field.pointer() : null;
    }
    Matcher entry = ENTRY.matcher(path);
    if (!entry.matches()) {
      return null;
    }
    Entries<?> list = LISTS.get(entry.group(1));
    if (list == null) {
      return null;
    }
    String rowField = list.fields().get(entry.group(3));
    int position = list.position(contract, Integer.parseInt(entry.group(2)), publicOnly);
    return rowField == null || position < 0
        ? null
        : list.pointer() + "/" + position + "/" + rowField;
  }

  /**
   * Builds the placed single-value paths of the contract record.
   *
   * @return the fields by p4kx path
   */
  @NotNull
  private static Map<String, Field> fields() {
    Map<String, Field> fields = new HashMap<>();
    put(fields, "contractGuid", "/contractGuid", CatalogueContractFacts::contractGuid);
    put(fields, "subContractGuid", "/subContractGuid", CatalogueContractFacts::subContractGuid);
    put(fields, "debugName", "/debugName", CatalogueContractFacts::debugName);
    put(fields, "handler", "/handler", CatalogueContractFacts::handler);
    put(fields, "generatorGuid", "/generatorGuid", CatalogueContractFacts::generatorGuid);
    put(
        fields,
        "generatorRecordPath",
        "/generatorRecordPath",
        CatalogueContractFacts::generatorRecordPath);
    put(fields, "templateGuid", "/templateGuid", CatalogueContractFacts::templateGuid);
    put(fields, "brokerEntryGuid", "/brokerEntryGuid", CatalogueContractFacts::brokerEntryGuid);
    put(fields, "missionTypeGuid", "/missionTypeGuid", CatalogueContractFacts::missionTypeGuid);
    put(fields, "factions.factionGuid", "/factionGuid", c -> c.faction().guid());
    put(fields, "factions.giverFactionGuid", "/giverFactionGuid", c -> c.giverFaction().guid());
    put(
        fields,
        "factions.giverSource",
        "/giverFactionSource",
        CatalogueContractFacts::giverFactionSource);
    put(fields, "minStandingGuid", "/minStandingGuid", CatalogueContractFacts::minStandingGuid);
    put(fields, "maxStandingGuid", "/maxStandingGuid", CatalogueContractFacts::maxStandingGuid);
    put(
        fields,
        "release.notForRelease",
        "/release/notForRelease",
        c -> c.release().notForRelease());
    put(
        fields,
        "release.workInProgress",
        "/release/workInProgress",
        c -> c.release().workInProgress());
    put(
        fields,
        "release.handlerNotForRelease",
        "/release/handlerNotForRelease",
        c -> c.release().handlerNotForRelease());
    put(
        fields,
        "release.handlerWorkInProgress",
        "/release/handlerWorkInProgress",
        c -> c.release().handlerWorkInProgress());
    put(
        fields,
        "cooldowns.hasPersonalCooldown",
        "/cooldowns/hasPersonalCooldown",
        c -> c.cooldowns().hasPersonalCooldown());
    put(
        fields,
        "cooldowns.personalCooldownTime",
        "/cooldowns/personalCooldownTime",
        c -> c.cooldowns().personalCooldownTime());
    put(
        fields,
        "cooldowns.personalCooldownTimeVariation",
        "/cooldowns/personalCooldownTimeVariation",
        c -> c.cooldowns().personalCooldownTimeVariation());
    put(
        fields,
        "cooldowns.abandonedCooldownTime",
        "/cooldowns/abandonedCooldownTime",
        c -> c.cooldowns().abandonedCooldownTime());
    put(
        fields,
        "cooldowns.abandonedCooldownTimeVariation",
        "/cooldowns/abandonedCooldownTimeVariation",
        c -> c.cooldowns().abandonedCooldownTimeVariation());
    put(fields, "cooldowns.layer", "/cooldowns/layer", c -> c.cooldowns().layer());
    put(fields, "timeToComplete", "/timeToComplete", CatalogueContractFacts::timeToComplete);
    put(fields, "buyInAmount", "/buyInAmount", CatalogueContractFacts::buyInAmount);
    put(
        fields,
        "offer.brokerFallback",
        "/offer/brokerFallback",
        CatalogueContractFacts::offerBrokerFallback);
    putRule(fields, "canBeShared", c -> c.rules().canBeShared());
    putRule(fields, "illegal", c -> c.rules().illegal());
    putRule(fields, "onceOnly", c -> c.rules().onceOnly());
    putRule(fields, "maxPlayersPerInstance", c -> c.rules().maxPlayersPerInstance());
    putRule(fields, "availableInPrison", c -> c.rules().availableInPrison());
    putRule(fields, "canReacceptAfterAbandoning", c -> c.rules().canReacceptAfterAbandoning());
    putRule(fields, "canReacceptAfterFailing", c -> c.rules().canReacceptAfterFailing());
    putRule(fields, "hideInMobiGlas", c -> c.rules().hideInMobiGlas());
    return Map.copyOf(fields);
  }

  /**
   * Adds one placed single-value path.
   *
   * @param fields the fields so far
   * @param path the p4kx path
   * @param pointer the row field's JSON Pointer
   * @param value reads the stored value
   */
  private static void put(
      @NotNull Map<String, Field> fields,
      @NotNull String path,
      @NotNull String pointer,
      @NotNull Function<CatalogueContractFacts, CatalogueAttested<?>> value) {
    fields.put(path, new Field(pointer, value));
  }

  /**
   * Adds the value and the layer of a layered rule.
   *
   * @param fields the fields so far
   * @param name the rule's name in p4kx and in the row
   * @param rule reads the stored rule
   */
  private static void putRule(
      @NotNull Map<String, Field> fields,
      @NotNull String name,
      @NotNull Function<CatalogueContractFacts, CatalogueContractFacts.Rule<?>> rule) {
    put(
        fields,
        "rules." + name + ".value",
        "/rules/" + name + "/value",
        c -> rule.apply(c).value());
    put(
        fields,
        "rules." + name + ".layer",
        "/rules/" + name + "/layer",
        c -> rule.apply(c).layer());
  }

  /**
   * A row field a correction can mark.
   *
   * @param pointer the field's JSON Pointer
   * @param value the stored value that decides whether the public variant delivers the field
   */
  private record Field(
      @NotNull String pointer,
      @NotNull Function<CatalogueContractFacts, CatalogueAttested<?>> value) {}

  /**
   * A list of the contract whose entries a correction can mark.
   *
   * @param pointer the list's JSON Pointer in the row
   * @param entries reads the stored entries
   * @param origin reads an entry's origin
   * @param fields the row field of each placed p4kx component
   * @param <T> the entry type
   */
  private record Entries<T>(
      @NotNull String pointer,
      @NotNull Function<CatalogueContractFacts, List<T>> entries,
      @NotNull Function<T, P4kValueOrigin> origin,
      @NotNull Map<String, String> fields) {

    /**
     * Finds the row position of a stored entry.
     *
     * @param contract the contract
     * @param index the entry's index in the stored list
     * @param publicOnly whether only entries attested as unencrypted are delivered
     * @return the position in the row's list, or {@code -1} when the row does not deliver it
     */
    int position(@NotNull CatalogueContractFacts contract, int index, boolean publicOnly) {
      List<T> all = entries.apply(contract);
      if (index >= all.size()) {
        return -1;
      }
      if (!publicOnly) {
        return index;
      }
      if (origin.apply(all.get(index)) != P4kValueOrigin.UNENCRYPTED) {
        return -1;
      }
      return (int)
          all.subList(0, index).stream()
              .filter(entry -> origin.apply(entry) == P4kValueOrigin.UNENCRYPTED)
              .count();
    }
  }
}
