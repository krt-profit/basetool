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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one P4K contract or sub contract the catalogue exchange delivers (REQ-CATX-021),
 * each single value with the origin the P4K import attested for it, each list entry with its own
 * origin; game texts are not part of it.
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID: the sub-contract GUID of a sub contract
 * @param contractGuid the contract's GUID, shared by a contract and its sub contracts
 * @param subContractGuid the sub-contract GUID, {@code null} for a contract
 * @param debugName the debug name
 * @param handler the handler's name
 * @param generatorGuid the GUID of the contract generator record
 * @param generatorRecordPath the generator's record path
 * @param templateGuid the GUID of the contract template
 * @param brokerEntryGuid the GUID of the mission broker entry
 * @param missionTypeGuid the GUID of the mission type
 * @param faction the faction reputation that owns the contract
 * @param giverFaction the faction reputation that gives the contract
 * @param giverFactionSource where the catalogue found the giver
 * @param minStandingGuid the GUID of the lowest standing that sees the contract
 * @param maxStandingGuid the GUID of the highest standing that sees the contract
 * @param release the release flags
 * @param cooldowns the cooldowns
 * @param timeToComplete the time to complete
 * @param buyInAmount the buy-in in aUEC
 * @param rules the layered rules
 * @param offerLocalityGuids the mission localities that offer the contract; no origin is attested
 * @param offerBrokerFallback whether the mission broker offers the contract where nothing else does
 * @param offerPlaces the starmap objects that offer the contract
 * @param pickupPlaces the places the contract picks a location from
 * @param blueprintRewards the blueprint pools the contract rewards from
 * @param reputationGains the reputation the contract grants
 * @param standingRequirements the standings the contract requires or excludes
 * @param fixedRewards the fixed currency rewards
 * @param locationQueries the location queries the contract binds
 * @param locationPrerequisites the location prerequisites of the contract
 * @param p4kDeletedAt when the P4K import last missed the contract, or {@code null}
 * @param p4kHiddenAt when a review hid the contract, or {@code null}
 */
public record CatalogueContractFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<UUID> contractGuid,
    @NotNull CatalogueAttested<UUID> subContractGuid,
    @NotNull CatalogueAttested<String> debugName,
    @NotNull CatalogueAttested<String> handler,
    @NotNull CatalogueAttested<UUID> generatorGuid,
    @NotNull CatalogueAttested<String> generatorRecordPath,
    @NotNull CatalogueAttested<UUID> templateGuid,
    @NotNull CatalogueAttested<UUID> brokerEntryGuid,
    @NotNull CatalogueAttested<UUID> missionTypeGuid,
    @NotNull FactionLink faction,
    @NotNull FactionLink giverFaction,
    @NotNull CatalogueAttested<String> giverFactionSource,
    @NotNull CatalogueAttested<UUID> minStandingGuid,
    @NotNull CatalogueAttested<UUID> maxStandingGuid,
    @NotNull Release release,
    @NotNull Cooldowns cooldowns,
    @NotNull CatalogueAttested<Double> timeToComplete,
    @NotNull CatalogueAttested<Long> buyInAmount,
    @NotNull Rules rules,
    @NotNull @Unmodifiable List<UUID> offerLocalityGuids,
    @NotNull CatalogueAttested<Boolean> offerBrokerFallback,
    @NotNull @Unmodifiable List<Place> offerPlaces,
    @NotNull @Unmodifiable List<Place> pickupPlaces,
    @NotNull @Unmodifiable List<BlueprintReward> blueprintRewards,
    @NotNull @Unmodifiable List<ReputationGain> reputationGains,
    @NotNull @Unmodifiable List<StandingRequirement> standingRequirements,
    @NotNull @Unmodifiable List<FixedReward> fixedRewards,
    @NotNull @Unmodifiable List<LocationQuery> locationQueries,
    @NotNull @Unmodifiable List<LocationPrerequisite> locationPrerequisites,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the lists. */
  public CatalogueContractFacts {
    offerLocalityGuids = List.copyOf(offerLocalityGuids);
    offerPlaces = List.copyOf(offerPlaces);
    pickupPlaces = List.copyOf(pickupPlaces);
    blueprintRewards = List.copyOf(blueprintRewards);
    reputationGains = List.copyOf(reputationGains);
    standingRequirements = List.copyOf(standingRequirements);
    fixedRewards = List.copyOf(fixedRewards);
    locationQueries = List.copyOf(locationQueries);
    locationPrerequisites = List.copyOf(locationPrerequisites);
  }

  /**
   * A link to a faction reputation by its P4K GUID.
   *
   * @param guid the faction reputation's GUID with its origin
   * @param id the Basetool id of that faction reputation, or {@code null} when the Basetool holds
   *     none of that GUID
   */
  public record FactionLink(@NotNull CatalogueAttested<UUID> guid, @Nullable UUID id) {}

  /**
   * The release flags of a contract and its handler.
   *
   * @param notForRelease the contract is not for release
   * @param workInProgress the contract is work in progress
   * @param handlerNotForRelease the handler is not for release
   * @param handlerWorkInProgress the handler is work in progress
   */
  public record Release(
      @NotNull CatalogueAttested<Boolean> notForRelease,
      @NotNull CatalogueAttested<Boolean> workInProgress,
      @NotNull CatalogueAttested<Boolean> handlerNotForRelease,
      @NotNull CatalogueAttested<Boolean> handlerWorkInProgress) {}

  /**
   * The cooldowns of a contract.
   *
   * @param hasPersonalCooldown whether completing the contract starts a personal cooldown
   * @param personalCooldownTime the personal cooldown
   * @param personalCooldownTimeVariation its variation
   * @param abandonedCooldownTime the cooldown after abandoning
   * @param abandonedCooldownTimeVariation its variation
   * @param layer the layer the cooldowns come from
   */
  public record Cooldowns(
      @NotNull CatalogueAttested<Boolean> hasPersonalCooldown,
      @NotNull CatalogueAttested<Double> personalCooldownTime,
      @NotNull CatalogueAttested<Double> personalCooldownTimeVariation,
      @NotNull CatalogueAttested<Double> abandonedCooldownTime,
      @NotNull CatalogueAttested<Double> abandonedCooldownTimeVariation,
      @NotNull CatalogueAttested<String> layer) {}

  /**
   * A layered rule: its value and the layer that sets it.
   *
   * @param value the value
   * @param layer the layer's name
   * @param <T> the value's type
   */
  public record Rule<T>(
      @NotNull CatalogueAttested<T> value, @NotNull CatalogueAttested<String> layer) {}

  /**
   * The layered rules of a contract.
   *
   * @param canBeShared whether the contract can be shared
   * @param illegal whether the contract is illegal
   * @param onceOnly whether the contract can be completed once only
   * @param maxPlayersPerInstance the most players per instance, {@code -1} for no limit
   * @param availableInPrison whether the contract is offered in prison
   * @param canReacceptAfterAbandoning whether it can be accepted again after abandoning
   * @param canReacceptAfterFailing whether it can be accepted again after failing
   * @param hideInMobiGlas whether the contract is hidden in the mobiGlas
   */
  public record Rules(
      @NotNull Rule<Boolean> canBeShared,
      @NotNull Rule<Boolean> illegal,
      @NotNull Rule<Boolean> onceOnly,
      @NotNull Rule<Integer> maxPlayersPerInstance,
      @NotNull Rule<Boolean> availableInPrison,
      @NotNull Rule<Boolean> canReacceptAfterAbandoning,
      @NotNull Rule<Boolean> canReacceptAfterFailing,
      @NotNull Rule<Boolean> hideInMobiGlas) {}

  /**
   * A starmap object the contract names, without its name.
   *
   * @param starmapObjectGuid the GUID of the starmap object, or {@code null}
   * @param objectType the object's type, or {@code null}
   * @param origin the strictest origin of the place's values, its name included
   */
  public record Place(
      @Nullable UUID starmapObjectGuid,
      @Nullable String objectType,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A blueprint pool the contract rewards from.
   *
   * @param poolGuid the GUID of the pool, or {@code null}
   * @param poolId the Basetool id of that pool, or {@code null} when the Basetool holds none
   * @param source what the reward belongs to, or {@code null}
   * @param chance the chance of the reward, or {@code null}
   * @param origin the strictest origin of the reward's values
   */
  public record BlueprintReward(
      @Nullable UUID poolGuid,
      @Nullable UUID poolId,
      @Nullable String source,
      @Nullable Double chance,
      @NotNull P4kValueOrigin origin) {}

  /**
   * Reputation the contract grants.
   *
   * @param factionGuid the GUID of the faction reputation, or {@code null}
   * @param factionId the Basetool id of that faction reputation, or {@code null}
   * @param scopeGuid the GUID of the reputation scope, or {@code null}
   * @param amount the amount, or {@code null}
   * @param origin the strictest origin of the gain's values
   */
  public record ReputationGain(
      @Nullable UUID factionGuid,
      @Nullable UUID factionId,
      @Nullable UUID scopeGuid,
      @Nullable Long amount,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A standing the contract requires or excludes.
   *
   * @param level the layer the requirement sits on, or {@code null}
   * @param exclude whether it excludes the standings instead of requiring them, or {@code null}
   * @param includePrerequisiteWhenSharing whether a shared contract checks it too, or {@code null}
   * @param factionGuid the GUID of the faction reputation, or {@code null}
   * @param factionId the Basetool id of that faction reputation, or {@code null}
   * @param scopeGuid the GUID of the reputation scope, or {@code null}
   * @param minStandingGuid the GUID of the lowest standing, or {@code null}
   * @param maxStandingGuid the GUID of the highest standing, or {@code null}
   * @param origin the strictest origin of the requirement's values
   */
  public record StandingRequirement(
      @Nullable String level,
      @Nullable Boolean exclude,
      @Nullable Boolean includePrerequisiteWhenSharing,
      @Nullable UUID factionGuid,
      @Nullable UUID factionId,
      @Nullable UUID scopeGuid,
      @Nullable UUID minStandingGuid,
      @Nullable UUID maxStandingGuid,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A fixed currency reward.
   *
   * @param currency the currency, or {@code null}
   * @param amount the amount, or {@code null}
   * @param maxAmount the upper bound, {@code 0} for none, or {@code null}
   * @param plusBonuses whether bonuses add to the amount, or {@code null}
   * @param origin the strictest origin of the reward's values
   */
  public record FixedReward(
      @Nullable String currency,
      @Nullable Long amount,
      @Nullable Long maxAmount,
      @Nullable Boolean plusBonuses,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A location query the contract binds, an opaque link into the location queries the catalogue
   * does not hold.
   *
   * @param variable the mission variable the query fills, or {@code null}
   * @param placeholder the name mission texts use for the variable, or {@code null}
   * @param level the layer the query sits on, or {@code null}
   * @param queryGuid the GUID of the location query, or {@code null}
   * @param origin the strictest origin of the entry's values
   */
  public record LocationQuery(
      @Nullable String variable,
      @Nullable String placeholder,
      @Nullable String level,
      @Nullable String queryGuid,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A location prerequisite of the contract.
   *
   * @param variable the mission variable the prerequisite reads, or {@code null}
   * @param placeholder the name mission texts use for the variable, or {@code null}
   * @param level the layer the prerequisite sits on, or {@code null}
   * @param locationLevelType the level of the location it requires, or {@code null}
   * @param origin the strictest origin of the entry's values
   */
  public record LocationPrerequisite(
      @Nullable String variable,
      @Nullable String placeholder,
      @Nullable String level,
      @Nullable String locationLevelType,
      @NotNull P4kValueOrigin origin) {}
}
