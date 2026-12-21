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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractScenarioFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every contract and contract scenario for the exchange catalogue snapshots
 * (REQ-CATX-021, REQ-CATX-022); titles, descriptions, contractors and place names are game texts
 * and stay behind, the display names among them come from {@code CatalogueDisplayNameReader}.
 */
@Service
@RequiredArgsConstructor
class CatalogueContractReaderService implements CatalogueContractReader {

  private final CatalogueContractFactsRepository contracts;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueContractFacts> allContracts() {
    Map<UUID, UUID> factionIds = byGuid(contracts.findAllFactionGuids());
    Map<UUID, UUID> poolIds = byGuid(contracts.findAllPoolGuids());
    return contracts.findAllContracts().stream()
        .map(row -> facts(row, factionIds, poolIds))
        .toList();
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueContractScenarioFacts> allScenarios() {
    Map<UUID, UUID> factionIds = byGuid(contracts.findAllFactionGuids());
    Map<UUID, UUID> poolIds = byGuid(contracts.findAllPoolGuids());
    return contracts.findAllScenariosWithTiers().stream()
        .map(row -> scenario(row, factionIds, poolIds))
        .toList();
  }

  /**
   * Indexes GUID and id pairs by GUID.
   *
   * @param pairs the pairs
   * @return the ids by GUID
   */
  @NotNull
  private static Map<UUID, UUID> byGuid(@NotNull List<CatalogueGuidId> pairs) {
    return pairs.stream().collect(Collectors.toMap(CatalogueGuidId::guid, CatalogueGuidId::id));
  }

  /**
   * Builds one contract's facts.
   *
   * @param row the contract
   * @param factionIds the faction reputations' ids by GUID
   * @param poolIds the blueprint pools' ids by GUID
   * @return the facts
   */
  @NotNull
  private static CatalogueContractFacts facts(
      @NotNull GameContract row,
      @NotNull Map<UUID, UUID> factionIds,
      @NotNull Map<UUID, UUID> poolIds) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    return new CatalogueContractFacts(
        row.getId(),
        row.getP4kUuid(),
        CatalogueAttested.of(origins, "contract_guid", row.getContractGuid()),
        CatalogueAttested.of(origins, "sub_contract_guid", row.getSubContractGuid()),
        CatalogueAttested.of(origins, P4kContractReconciler.DEBUG_NAME, row.getDebugName()),
        CatalogueAttested.of(origins, "handler", row.getHandler()),
        CatalogueAttested.of(origins, "generator_guid", row.getGeneratorGuid()),
        CatalogueAttested.of(origins, "generator_record_path", row.getGeneratorRecordPath()),
        CatalogueAttested.of(origins, "template_guid", row.getTemplateGuid()),
        CatalogueAttested.of(origins, "broker_entry_guid", row.getBrokerEntryGuid()),
        CatalogueAttested.of(origins, "mission_type_guid", row.getMissionTypeGuid()),
        factionLink(
            CatalogueAttested.of(
                origins, "faction_reputation_guid", row.getFactionReputationGuid()),
            factionIds),
        factionLink(
            CatalogueAttested.of(
                origins, "giver_faction_reputation_guid", row.getGiverFactionReputationGuid()),
            factionIds),
        CatalogueAttested.of(origins, "giver_faction_source", row.getGiverFactionSource()),
        CatalogueAttested.of(origins, "min_standing_guid", row.getMinStandingGuid()),
        CatalogueAttested.of(origins, "max_standing_guid", row.getMaxStandingGuid()),
        new CatalogueContractFacts.Release(
            CatalogueAttested.of(origins, "not_for_release", row.getNotForRelease()),
            CatalogueAttested.of(origins, "work_in_progress", row.getWorkInProgress()),
            CatalogueAttested.of(origins, "handler_not_for_release", row.getHandlerNotForRelease()),
            CatalogueAttested.of(
                origins, "handler_work_in_progress", row.getHandlerWorkInProgress())),
        new CatalogueContractFacts.Cooldowns(
            CatalogueAttested.of(origins, "has_personal_cooldown", row.getHasPersonalCooldown()),
            CatalogueAttested.of(origins, "personal_cooldown_time", row.getPersonalCooldownTime()),
            CatalogueAttested.of(
                origins,
                "personal_cooldown_time_variation",
                row.getPersonalCooldownTimeVariation()),
            CatalogueAttested.of(
                origins, "abandoned_cooldown_time", row.getAbandonedCooldownTime()),
            CatalogueAttested.of(
                origins,
                "abandoned_cooldown_time_variation",
                row.getAbandonedCooldownTimeVariation()),
            CatalogueAttested.of(origins, "cooldown_layer", row.getCooldownLayer())),
        CatalogueAttested.of(origins, "time_to_complete", row.getTimeToComplete()),
        CatalogueAttested.of(origins, "buy_in_amount", row.getBuyInAmount()),
        rules(row, origins),
        row.getOfferLocalityGuids(),
        CatalogueAttested.of(origins, "offer_broker_fallback", row.getOfferBrokerFallback()),
        row.getOfferPlaces().stream().map(CatalogueContractReaderService::place).toList(),
        row.getPickupPlaces().stream().map(CatalogueContractReaderService::place).toList(),
        row.getBlueprintRewards().stream()
            .map(reward ->
                new CatalogueContractFacts.BlueprintReward(
                    reward.poolGuid(),
                    idOf(poolIds, reward.poolGuid()),
                    reward.source(),
                    reward.chance(),
                    originOf(reward.p4kValueOrigin())))
            .toList(),
        row.getReputationGains().stream()
            .map(gain ->
                new CatalogueContractFacts.ReputationGain(
                    gain.factionReputationGuid(),
                    idOf(factionIds, gain.factionReputationGuid()),
                    gain.scopeGuid(),
                    gain.amount(),
                    originOf(gain.p4kValueOrigin())))
            .toList(),
        row.getStandingRequirements().stream()
            .map(requirement ->
                new CatalogueContractFacts.StandingRequirement(
                    requirement.level(),
                    requirement.exclude(),
                    requirement.includePrerequisiteWhenSharing(),
                    requirement.factionReputationGuid(),
                    idOf(factionIds, requirement.factionReputationGuid()),
                    requirement.scopeGuid(),
                    requirement.minStandingGuid(),
                    requirement.maxStandingGuid(),
                    originOf(requirement.p4kValueOrigin())))
            .toList(),
        row.getFixedRewards().stream()
            .map(reward ->
                new CatalogueContractFacts.FixedReward(
                    reward.currency(),
                    reward.amount(),
                    reward.maxAmount(),
                    reward.plusBonuses(),
                    originOf(reward.p4kValueOrigin())))
            .toList(),
        row.getLocationQueries().stream()
            .map(query ->
                new CatalogueContractFacts.LocationQuery(
                    query.variable(),
                    query.placeholder(),
                    query.level(),
                    query.queryGuid(),
                    originOf(query.origin())))
            .toList(),
        row.getLocationPrerequisites().stream()
            .map(prerequisite ->
                new CatalogueContractFacts.LocationPrerequisite(
                    prerequisite.variable(),
                    prerequisite.placeholder(),
                    prerequisite.level(),
                    prerequisite.locationLevelType(),
                    originOf(prerequisite.origin())))
            .toList(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt());
  }

  /**
   * Reads a contract's layered rules, each value and layer with its own attested origin.
   *
   * @param row the contract
   * @param origins the contract's attestations
   * @return the rules
   */
  @NotNull
  private static CatalogueContractFacts.Rules rules(
      @NotNull GameContract row, @NotNull P4kValueOrigins origins) {
    return new CatalogueContractFacts.Rules(
        rule(origins, "can_be_shared", row.getCanBeShared(), row.getCanBeSharedLayer()),
        rule(origins, "illegal", row.getIllegal(), row.getIllegalLayer()),
        rule(origins, "once_only", row.getOnceOnly(), row.getOnceOnlyLayer()),
        rule(
            origins,
            "max_players_per_instance",
            row.getMaxPlayersPerInstance(),
            row.getMaxPlayersPerInstanceLayer()),
        rule(
            origins,
            "available_in_prison",
            row.getAvailableInPrison(),
            row.getAvailableInPrisonLayer()),
        rule(
            origins,
            "can_reaccept_after_abandoning",
            row.getCanReacceptAfterAbandoning(),
            row.getCanReacceptAfterAbandoningLayer()),
        rule(
            origins,
            "can_reaccept_after_failing",
            row.getCanReacceptAfterFailing(),
            row.getCanReacceptAfterFailingLayer()),
        rule(origins, "hide_in_mobiglas", row.getHideInMobiGlas(), row.getHideInMobiGlasLayer()));
  }

  /**
   * Reads one layered rule; the layer column is the value column's name with {@code _layer}.
   *
   * @param origins the contract's attestations
   * @param column the value column
   * @param value the stored value
   * @param layer the stored layer
   * @param <T> the value's type
   * @return the rule
   */
  @NotNull
  private static <T> CatalogueContractFacts.Rule<T> rule(
      @NotNull P4kValueOrigins origins,
      @NotNull String column,
      @Nullable T value,
      @Nullable String layer) {
    return new CatalogueContractFacts.Rule<>(
        CatalogueAttested.of(origins, column, value),
        CatalogueAttested.of(origins, column + "_layer", layer));
  }

  /**
   * Links a faction reputation GUID to the Basetool's row of it.
   *
   * @param guid the attested GUID
   * @param factionIds the faction reputations' ids by GUID
   * @return the link
   */
  @NotNull
  private static CatalogueContractFacts.FactionLink factionLink(
      @NotNull CatalogueAttested<UUID> guid, @NotNull Map<UUID, UUID> factionIds) {
    return new CatalogueContractFacts.FactionLink(guid, idOf(factionIds, guid.value()));
  }

  /**
   * Reads a place without its name, a game text.
   *
   * @param place the stored place
   * @return its facts
   */
  @NotNull
  private static CatalogueContractFacts.Place place(@NotNull GameContractPlace place) {
    return new CatalogueContractFacts.Place(
        place.starmapObjectGuid(), place.objectType(), originOf(place.p4kValueOrigin()));
  }

  /**
   * Builds one scenario's facts.
   *
   * @param row the scenario
   * @param factionIds the faction reputations' ids by GUID
   * @param poolIds the blueprint pools' ids by GUID
   * @return the facts
   */
  @NotNull
  private static CatalogueContractScenarioFacts scenario(
      @NotNull GameContractScenario row,
      @NotNull Map<UUID, UUID> factionIds,
      @NotNull Map<UUID, UUID> poolIds) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    Function<UUID, CatalogueContractScenarioFacts.PoolLink> pool =
        guid -> new CatalogueContractScenarioFacts.PoolLink(guid, poolIds.get(guid));
    return new CatalogueContractScenarioFacts(
        row.getId(),
        row.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, row.getClassName()),
        CatalogueAttested.of(
            origins, P4kContractScenarioReconciler.RECORD_PATH, row.getRecordPath()),
        row.getTiers().stream()
            .map(tier ->
                new CatalogueContractScenarioFacts.Tier(
                    tier.factionIndex(),
                    tier.factionGuid(),
                    tier.factionReputationGuid(),
                    idOf(factionIds, tier.factionReputationGuid()),
                    tier.pointsAsPercent(),
                    tier.progressionIndex(),
                    tier.completionType(),
                    tier.minMultiplierThreshold(),
                    tier.tierIndex(),
                    tier.minPoints(),
                    tier.globalPointsMultiplier(),
                    tier.badgeToAward(),
                    tier.blueprintPoolGuids().stream().map(pool).toList(),
                    originOf(tier.p4kValueOrigin())))
            .toList(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt());
  }

  /**
   * Looks up the Basetool id of a GUID.
   *
   * @param ids the ids by GUID
   * @param guid the GUID, or {@code null}
   * @return the id, or {@code null} for none
   */
  @Nullable
  private static UUID idOf(@NotNull Map<UUID, UUID> ids, @Nullable UUID guid) {
    return guid == null ? null : ids.get(guid);
  }

  /**
   * Reads a list entry's stored origin, fail-closed.
   *
   * @param origin the stored origin, or {@code null}
   * @return the origin, {@link P4kValueOrigin#ENCRYPTED} when none is stored
   */
  @NotNull
  private static P4kValueOrigin originOf(@Nullable P4kValueOrigin origin) {
    return origin == null ? P4kValueOrigin.ENCRYPTED : origin;
  }
}
