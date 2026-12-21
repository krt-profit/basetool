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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A contract or sub contract of the catalogue ({@code projections.contracts}), keyed by its own
 * GUID: the sub-contract GUID of a sub contract, the contract GUID of any other row (REQ-P4K-109).
 *
 * @param guid the row's own GUID, the sub-contract GUID when the row has one
 * @param contractGuid the GUID of the contract, shared by a contract and its sub contracts
 * @param subContractGuid the sub-contract GUID, or {@code null} for a contract
 * @param debugName the debug name, an identifier shared by a contract and its sub contracts
 * @param identityOrigin the origin of the GUIDs and the debug name
 * @param handler the handler's name; the absent value when the catalogue states none
 * @param generatorGuid the GUID of the contract generator record
 * @param generatorRecordPath the generator's record path without {@code .xml}
 * @param templateGuid the GUID of the contract template
 * @param brokerEntryGuid the GUID of the mission broker entry
 * @param missionTypeGuid the GUID of the mission type
 * @param title the title, a game text; {@code null} when the catalogue names none
 * @param description the description, a game text; {@code null} when the catalogue names none
 * @param missionType the mission type's name, a game text; {@code null} when the catalogue names
 *     none
 * @param contractor the contractor's name, a game text; {@code null} when the catalogue names none
 * @param factions the faction reputations that offer and own the contract
 * @param minStandingGuid the GUID of the lowest standing that sees the contract
 * @param maxStandingGuid the GUID of the highest standing that sees the contract
 * @param release the release flags of the contract and its handler
 * @param cooldowns the cooldowns after completing and abandoning the contract
 * @param timeToComplete the time to complete as the catalogue states it
 * @param buyInAmount the buy-in in aUEC
 * @param rules the layered rules of the contract
 * @param offer where the contract is offered
 * @param pickupPlaces the places the contract picks a location from, in the catalogue's order
 * @param blueprintRewards the blueprint pools the contract rewards from, in the catalogue's order
 * @param reputationGains the reputation the contract grants, in the catalogue's order
 * @param standingRequirements the standings the contract requires, in the catalogue's order
 * @param fixedRewards the fixed currency rewards, in the catalogue's order
 * @param locationQueries the location queries the contract binds, opaque links
 * @param locationPrerequisites the location prerequisites, opaque links
 */
public record P4kContractDto(
    @Nullable String guid,
    @Nullable String contractGuid,
    @Nullable String subContractGuid,
    @Nullable String debugName,
    @NotNull P4kValueOrigin identityOrigin,
    @NotNull P4kSourced<String> handler,
    @NotNull P4kSourced<String> generatorGuid,
    @NotNull P4kSourced<String> generatorRecordPath,
    @NotNull P4kSourced<String> templateGuid,
    @NotNull P4kSourced<String> brokerEntryGuid,
    @NotNull P4kSourced<String> missionTypeGuid,
    @Nullable P4kLocalisedText title,
    @Nullable P4kLocalisedText description,
    @Nullable P4kLocalisedText missionType,
    @Nullable P4kLocalisedText contractor,
    @NotNull Factions factions,
    @NotNull P4kSourced<String> minStandingGuid,
    @NotNull P4kSourced<String> maxStandingGuid,
    @NotNull Release release,
    @NotNull Cooldowns cooldowns,
    @NotNull P4kSourced<Double> timeToComplete,
    @NotNull P4kSourced<Long> buyInAmount,
    @NotNull Rules rules,
    @NotNull Offer offer,
    @NotNull List<Place> pickupPlaces,
    @NotNull List<BlueprintReward> blueprintRewards,
    @NotNull List<ReputationGain> reputationGains,
    @NotNull List<StandingRequirement> standingRequirements,
    @NotNull List<FixedReward> fixedRewards,
    @NotNull List<LocationQuery> locationQueries,
    @NotNull List<LocationPrerequisite> locationPrerequisites)
    implements P4kRecord {

  /**
   * Copies the lists.
   *
   * @param guid the row's own GUID
   * @param contractGuid the contract GUID
   * @param subContractGuid the sub-contract GUID, or {@code null}
   * @param debugName the debug name
   * @param identityOrigin the identity's origin
   * @param handler the handler's name
   * @param generatorGuid the generator's GUID
   * @param generatorRecordPath the generator's record path
   * @param templateGuid the template's GUID
   * @param brokerEntryGuid the broker entry's GUID
   * @param missionTypeGuid the mission type's GUID
   * @param title the title
   * @param description the description
   * @param missionType the mission type's name
   * @param contractor the contractor's name
   * @param factions the factions
   * @param minStandingGuid the lowest standing
   * @param maxStandingGuid the highest standing
   * @param release the release flags
   * @param cooldowns the cooldowns
   * @param timeToComplete the time to complete
   * @param buyInAmount the buy-in
   * @param rules the layered rules
   * @param offer the offer
   * @param pickupPlaces the pickup places
   * @param blueprintRewards the blueprint rewards
   * @param reputationGains the reputation gains
   * @param standingRequirements the standing requirements
   * @param fixedRewards the fixed rewards
   * @param locationQueries the location queries
   * @param locationPrerequisites the location prerequisites
   */
  public P4kContractDto {
    pickupPlaces = List.copyOf(pickupPlaces);
    blueprintRewards = List.copyOf(blueprintRewards);
    reputationGains = List.copyOf(reputationGains);
    standingRequirements = List.copyOf(standingRequirements);
    fixedRewards = List.copyOf(fixedRewards);
    locationQueries = List.copyOf(locationQueries);
    locationPrerequisites = List.copyOf(locationPrerequisites);
  }

  /**
   * Returns the debug name, which stands in for a class name: a contract has no record of its own.
   *
   * @return the debug name, or {@code null}
   */
  @Override
  @Nullable
  public String className() {
    return debugName;
  }

  /**
   * Returns the generator's record path, the record the contract is authored in.
   *
   * @return the record path, or {@code null}
   */
  @Override
  @Nullable
  public String recordPath() {
    return generatorRecordPath.value();
  }

  /**
   * Returns no name: the title is a game text and never names a row (REQ-P4K-033).
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }

  /**
   * The faction reputations of a contract.
   *
   * @param factionGuid the GUID of the faction reputation that owns the contract
   * @param giverFactionGuid the GUID of the faction reputation that gives the contract
   * @param giverSource where the catalogue found the giver, e.g. {@code handler}
   */
  public record Factions(
      @NotNull P4kSourced<String> factionGuid,
      @NotNull P4kSourced<String> giverFactionGuid,
      @NotNull P4kSourced<String> giverSource) {}

  /**
   * The release flags of a contract; each is the absent value when the catalogue states none.
   *
   * @param notForRelease the contract is not for release
   * @param workInProgress the contract is work in progress
   * @param handlerNotForRelease the handler is not for release
   * @param handlerWorkInProgress the handler is work in progress
   */
  public record Release(
      @NotNull P4kSourced<Boolean> notForRelease,
      @NotNull P4kSourced<Boolean> workInProgress,
      @NotNull P4kSourced<Boolean> handlerNotForRelease,
      @NotNull P4kSourced<Boolean> handlerWorkInProgress) {}

  /**
   * The cooldowns of a contract.
   *
   * @param hasPersonalCooldown whether completing the contract starts a personal cooldown
   * @param personalCooldownTime the personal cooldown
   * @param personalCooldownTimeVariation the variation of the personal cooldown
   * @param abandonedCooldownTime the cooldown after abandoning
   * @param abandonedCooldownTimeVariation the variation of that cooldown
   * @param layer the layer the cooldowns come from, e.g. {@code handler}
   */
  public record Cooldowns(
      @NotNull P4kSourced<Boolean> hasPersonalCooldown,
      @NotNull P4kSourced<Double> personalCooldownTime,
      @NotNull P4kSourced<Double> personalCooldownTimeVariation,
      @NotNull P4kSourced<Double> abandonedCooldownTime,
      @NotNull P4kSourced<Double> abandonedCooldownTimeVariation,
      @NotNull P4kSourced<String> layer) {}

  /**
   * A value of a contract together with the layer that sets it: the template, the handler, the
   * contract or the sub contract.
   *
   * @param value the value
   * @param layer the layer's name
   * @param <T> the value type
   */
  public record Layered<T>(@NotNull P4kSourced<T> value, @NotNull P4kSourced<String> layer) {}

  /**
   * The layered rules of a contract.
   *
   * @param canBeShared whether the contract can be shared
   * @param illegal whether the contract is illegal
   * @param onceOnly whether the contract can be completed once only
   * @param maxPlayersPerInstance the most players per instance, {@code -1} for no limit
   * @param availableInPrison whether the contract is offered in prison
   * @param canReacceptAfterAbandoning whether the contract can be accepted again after abandoning
   * @param canReacceptAfterFailing whether the contract can be accepted again after failing
   * @param hideInMobiGlas whether the contract is hidden in the mobiGlas
   */
  public record Rules(
      @NotNull Layered<Boolean> canBeShared,
      @NotNull Layered<Boolean> illegal,
      @NotNull Layered<Boolean> onceOnly,
      @NotNull Layered<Integer> maxPlayersPerInstance,
      @NotNull Layered<Boolean> availableInPrison,
      @NotNull Layered<Boolean> canReacceptAfterAbandoning,
      @NotNull Layered<Boolean> canReacceptAfterFailing,
      @NotNull Layered<Boolean> hideInMobiGlas) {}

  /**
   * Where a contract is offered.
   *
   * @param localityGuids the GUIDs of the mission localities that offer it, in the catalogue's
   *     order
   * @param places the starmap objects that offer it, in the catalogue's order
   * @param brokerFallback whether the mission broker offers it where nothing else does
   */
  public record Offer(
      @NotNull List<String> localityGuids,
      @NotNull List<Place> places,
      @NotNull P4kSourced<Boolean> brokerFallback) {

    /**
     * Copies the lists.
     *
     * @param localityGuids the locality GUIDs
     * @param places the places
     * @param brokerFallback the broker fallback
     */
    public Offer {
      localityGuids = List.copyOf(localityGuids);
      places = List.copyOf(places);
    }
  }

  /**
   * A starmap object a contract names.
   *
   * @param starmapObjectGuid the GUID of the starmap object
   * @param objectType the object's type, e.g. {@code Planet}
   * @param name the place's name, a game text; {@code null} when the catalogue names none
   * @param origin the strictest origin of the place's values
   */
  public record Place(
      @Nullable String starmapObjectGuid,
      @Nullable String objectType,
      @Nullable P4kLocalisedText name,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A blueprint pool a contract rewards from.
   *
   * @param poolGuid the GUID of the pool, matched against {@code blueprint_pool.p4k_uuid}
   * @param source what the reward belongs to, e.g. {@code result}
   * @param chance the chance of the reward, or {@code null} when the catalogue states none
   * @param origin the strictest origin of the reward's values
   */
  public record BlueprintReward(
      @Nullable String poolGuid,
      @Nullable String source,
      @Nullable Double chance,
      @NotNull P4kValueOrigin origin) {}

  /**
   * Reputation a contract grants.
   *
   * @param factionReputationGuid the GUID of the faction reputation
   * @param scopeGuid the GUID of the reputation scope
   * @param amount the amount, or {@code null} when the catalogue states none
   * @param origin the strictest origin of the gain's values
   */
  public record ReputationGain(
      @Nullable String factionReputationGuid,
      @Nullable String scopeGuid,
      @Nullable Long amount,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A standing a contract requires.
   *
   * @param level the layer the requirement sits on, e.g. {@code contract}
   * @param exclude whether the requirement excludes the standings instead of requiring them
   * @param includePrerequisiteWhenSharing whether a shared contract checks the requirement too
   * @param factionReputationGuid the GUID of the faction reputation
   * @param scopeGuid the GUID of the reputation scope
   * @param minStandingGuid the GUID of the lowest standing, or {@code null}
   * @param maxStandingGuid the GUID of the highest standing, or {@code null}
   * @param origin the strictest origin of the requirement's values
   */
  public record StandingRequirement(
      @Nullable String level,
      @Nullable Boolean exclude,
      @Nullable Boolean includePrerequisiteWhenSharing,
      @Nullable String factionReputationGuid,
      @Nullable String scopeGuid,
      @Nullable String minStandingGuid,
      @Nullable String maxStandingGuid,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A fixed currency reward.
   *
   * @param currency the currency, e.g. {@code UEC}
   * @param amount the amount
   * @param max the upper bound, {@code 0} for none
   * @param plusBonuses whether bonuses add to the amount
   * @param origin the strictest origin of the reward's values
   */
  public record FixedReward(
      @Nullable String currency,
      @Nullable Long amount,
      @Nullable Long max,
      @Nullable Boolean plusBonuses,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A location query a contract binds, an opaque link into the omitted location queries.
   *
   * @param variable the mission variable the query fills
   * @param placeholder the name mission texts use for the variable, e.g. {@code Location}, or
   *     {@code null}
   * @param level the layer the query sits on
   * @param queryGuid the GUID of the location query
   * @param origin the strictest origin of the entry's values (REQ-P4K-085); {@code null} for an
   *     entry stored without one, read as {@link P4kValueOrigin#ENCRYPTED}
   */
  public record LocationQuery(
      @Nullable String variable,
      @Nullable String placeholder,
      @Nullable String level,
      @Nullable String queryGuid,
      @Nullable P4kValueOrigin origin) {}

  /**
   * A location prerequisite of a contract, an opaque link into the omitted mission flows.
   *
   * @param variable the mission variable the prerequisite reads
   * @param placeholder the name mission texts use for the variable, e.g. {@code Location}, or
   *     {@code null}
   * @param level the layer the prerequisite sits on
   * @param locationLevelType the level of the location it requires, e.g. {@code LocalSystem}
   * @param origin the strictest origin of the entry's values (REQ-P4K-085); {@code null} for an
   *     entry stored without one, read as {@link P4kValueOrigin#ENCRYPTED}
   */
  public record LocationPrerequisite(
      @Nullable String variable,
      @Nullable String placeholder,
      @Nullable String level,
      @Nullable String locationLevelType,
      @Nullable P4kValueOrigin origin) {}
}
