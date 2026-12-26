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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.Layered;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's contracts and sub contracts (REQ-P4K-109): each is matched by its own P4K
 * GUID or added, and every column mirrors the catalogue; what the catalogue cannot read or does not
 * tell about keeps the stored value without an attestation. An unreleased contract is stored too,
 * its release flags kept as facts.
 */
@Component
@RequiredArgsConstructor
public class P4kContractReconciler {

  /** The report column of the debug name. */
  static final String DEBUG_NAME = "debug_name";

  /** The columns the catalogue states as single values, in report order. */
  private static final P4kMirroredFacts<P4kContractDto, GameContract> COLUMNS =
      new P4kMirroredFacts<>(
          List.of(
              new Fact<>(
                  DEBUG_NAME,
                  GameContract::getDebugName,
                  GameContract::setDebugName,
                  r -> P4kSourced.of(r.debugName(), r.identityOrigin())),
              new Fact<>(
                  "contract_guid",
                  GameContract::getContractGuid,
                  GameContract::setContractGuid,
                  r -> r.contractGuid().map(P4kGuids::parse).and(r.identityOrigin())),
              new Fact<>(
                  "sub_contract_guid",
                  GameContract::getSubContractGuid,
                  GameContract::setSubContractGuid,
                  r -> r.subContractGuid().map(P4kGuids::parse).and(r.identityOrigin())),
              new Fact<>(
                  "handler",
                  GameContract::getHandler,
                  GameContract::setHandler,
                  P4kContractDto::handler),
              uuid(
                  "generator_guid",
                  GameContract::getGeneratorGuid,
                  GameContract::setGeneratorGuid,
                  P4kContractDto::generatorGuid),
              new Fact<>(
                  "generator_record_path",
                  GameContract::getGeneratorRecordPath,
                  GameContract::setGeneratorRecordPath,
                  P4kContractDto::generatorRecordPath),
              uuid(
                  "template_guid",
                  GameContract::getTemplateGuid,
                  GameContract::setTemplateGuid,
                  P4kContractDto::templateGuid),
              uuid(
                  "broker_entry_guid",
                  GameContract::getBrokerEntryGuid,
                  GameContract::setBrokerEntryGuid,
                  P4kContractDto::brokerEntryGuid),
              uuid(
                  "mission_type_guid",
                  GameContract::getMissionTypeGuid,
                  GameContract::setMissionTypeGuid,
                  P4kContractDto::missionTypeGuid),
              uuid(
                  "faction_reputation_guid",
                  GameContract::getFactionReputationGuid,
                  GameContract::setFactionReputationGuid,
                  r -> r.factions().factionGuid()),
              uuid(
                  "giver_faction_reputation_guid",
                  GameContract::getGiverFactionReputationGuid,
                  GameContract::setGiverFactionReputationGuid,
                  r -> r.factions().giverFactionGuid()),
              new Fact<>(
                  "giver_faction_source",
                  GameContract::getGiverFactionSource,
                  GameContract::setGiverFactionSource,
                  r -> r.factions().giverSource()),
              uuid(
                  "min_standing_guid",
                  GameContract::getMinStandingGuid,
                  GameContract::setMinStandingGuid,
                  P4kContractDto::minStandingGuid),
              uuid(
                  "max_standing_guid",
                  GameContract::getMaxStandingGuid,
                  GameContract::setMaxStandingGuid,
                  P4kContractDto::maxStandingGuid),
              new Fact<>(
                  "not_for_release",
                  GameContract::getNotForRelease,
                  GameContract::setNotForRelease,
                  r -> r.release().notForRelease()),
              new Fact<>(
                  "work_in_progress",
                  GameContract::getWorkInProgress,
                  GameContract::setWorkInProgress,
                  r -> r.release().workInProgress()),
              new Fact<>(
                  "handler_not_for_release",
                  GameContract::getHandlerNotForRelease,
                  GameContract::setHandlerNotForRelease,
                  r -> r.release().handlerNotForRelease()),
              new Fact<>(
                  "handler_work_in_progress",
                  GameContract::getHandlerWorkInProgress,
                  GameContract::setHandlerWorkInProgress,
                  r -> r.release().handlerWorkInProgress()),
              new Fact<>(
                  "has_personal_cooldown",
                  GameContract::getHasPersonalCooldown,
                  GameContract::setHasPersonalCooldown,
                  r -> r.cooldowns().hasPersonalCooldown()),
              new Fact<>(
                  "personal_cooldown_time",
                  GameContract::getPersonalCooldownTime,
                  GameContract::setPersonalCooldownTime,
                  r -> r.cooldowns().personalCooldownTime()),
              new Fact<>(
                  "personal_cooldown_time_variation",
                  GameContract::getPersonalCooldownTimeVariation,
                  GameContract::setPersonalCooldownTimeVariation,
                  r -> r.cooldowns().personalCooldownTimeVariation()),
              new Fact<>(
                  "abandoned_cooldown_time",
                  GameContract::getAbandonedCooldownTime,
                  GameContract::setAbandonedCooldownTime,
                  r -> r.cooldowns().abandonedCooldownTime()),
              new Fact<>(
                  "abandoned_cooldown_time_variation",
                  GameContract::getAbandonedCooldownTimeVariation,
                  GameContract::setAbandonedCooldownTimeVariation,
                  r -> r.cooldowns().abandonedCooldownTimeVariation()),
              new Fact<>(
                  "cooldown_layer",
                  GameContract::getCooldownLayer,
                  GameContract::setCooldownLayer,
                  r -> r.cooldowns().layer()),
              new Fact<>(
                  "time_to_complete",
                  GameContract::getTimeToComplete,
                  GameContract::setTimeToComplete,
                  P4kContractDto::timeToComplete),
              new Fact<>(
                  "buy_in_amount",
                  GameContract::getBuyInAmount,
                  GameContract::setBuyInAmount,
                  P4kContractDto::buyInAmount),
              new Fact<>(
                  "offer_broker_fallback",
                  GameContract::getOfferBrokerFallback,
                  GameContract::setOfferBrokerFallback,
                  r -> r.offer().brokerFallback())));

  /** The layered rules, each stored as a value column and a layer column. */
  private static final P4kMirroredFacts<P4kContractDto, GameContract> RULE_COLUMNS =
      new P4kMirroredFacts<>(
          List.of(
                  layered(
                      "can_be_shared",
                      GameContract::getCanBeShared,
                      GameContract::setCanBeShared,
                      GameContract::getCanBeSharedLayer,
                      GameContract::setCanBeSharedLayer,
                      r -> r.rules().canBeShared()),
                  layered(
                      "illegal",
                      GameContract::getIllegal,
                      GameContract::setIllegal,
                      GameContract::getIllegalLayer,
                      GameContract::setIllegalLayer,
                      r -> r.rules().illegal()),
                  layered(
                      "once_only",
                      GameContract::getOnceOnly,
                      GameContract::setOnceOnly,
                      GameContract::getOnceOnlyLayer,
                      GameContract::setOnceOnlyLayer,
                      r -> r.rules().onceOnly()),
                  layered(
                      "max_players_per_instance",
                      GameContract::getMaxPlayersPerInstance,
                      GameContract::setMaxPlayersPerInstance,
                      GameContract::getMaxPlayersPerInstanceLayer,
                      GameContract::setMaxPlayersPerInstanceLayer,
                      r -> r.rules().maxPlayersPerInstance()),
                  layered(
                      "available_in_prison",
                      GameContract::getAvailableInPrison,
                      GameContract::setAvailableInPrison,
                      GameContract::getAvailableInPrisonLayer,
                      GameContract::setAvailableInPrisonLayer,
                      r -> r.rules().availableInPrison()),
                  layered(
                      "can_reaccept_after_abandoning",
                      GameContract::getCanReacceptAfterAbandoning,
                      GameContract::setCanReacceptAfterAbandoning,
                      GameContract::getCanReacceptAfterAbandoningLayer,
                      GameContract::setCanReacceptAfterAbandoningLayer,
                      r -> r.rules().canReacceptAfterAbandoning()),
                  layered(
                      "can_reaccept_after_failing",
                      GameContract::getCanReacceptAfterFailing,
                      GameContract::setCanReacceptAfterFailing,
                      GameContract::getCanReacceptAfterFailingLayer,
                      GameContract::setCanReacceptAfterFailingLayer,
                      r -> r.rules().canReacceptAfterFailing()),
                  layered(
                      "hide_in_mobiglas",
                      GameContract::getHideInMobiGlas,
                      GameContract::setHideInMobiGlas,
                      GameContract::getHideInMobiGlasLayer,
                      GameContract::setHideInMobiGlasLayer,
                      r -> r.rules().hideInMobiGlas()))
              .stream()
              .<Fact<P4kContractDto, GameContract, ?>>flatMap(List::stream)
              .toList());

  /** The lists; an entry carries its own origin, a locality GUID none. */
  private static final P4kMirroredFacts<P4kContractDto, GameContract> LISTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.entries(
                  "pickup_places",
                  GameContract::getPickupPlaces,
                  GameContract::setPickupPlaces,
                  each(P4kContractDto::pickupPlaces, P4kContractReconciler::place),
                  place -> place.withP4kValueOrigin(null)),
              Fact.entries(
                  "offer_places",
                  GameContract::getOfferPlaces,
                  GameContract::setOfferPlaces,
                  each(record -> record.offer().places(), P4kContractReconciler::place),
                  place -> place.withP4kValueOrigin(null)),
              Fact.entries(
                  "offer_locality_guids",
                  GameContract::getOfferLocalityGuids,
                  GameContract::setOfferLocalityGuids,
                  each(record -> record.offer().localityGuids(), P4kGuids::parse),
                  UnaryOperator.identity()),
              Fact.entries(
                  "blueprint_rewards",
                  GameContract::getBlueprintRewards,
                  GameContract::setBlueprintRewards,
                  each(P4kContractDto::blueprintRewards, P4kContractReconciler::blueprintReward),
                  reward -> reward.withP4kValueOrigin(null)),
              Fact.entries(
                  "reputation_gains",
                  GameContract::getReputationGains,
                  GameContract::setReputationGains,
                  each(P4kContractDto::reputationGains, P4kContractReconciler::reputationGain),
                  gain -> gain.withP4kValueOrigin(null)),
              Fact.entries(
                  "standing_requirements",
                  GameContract::getStandingRequirements,
                  GameContract::setStandingRequirements,
                  each(
                      P4kContractDto::standingRequirements,
                      P4kContractReconciler::standingRequirement),
                  requirement -> requirement.withP4kValueOrigin(null)),
              Fact.entries(
                  "fixed_rewards",
                  GameContract::getFixedRewards,
                  GameContract::setFixedRewards,
                  each(P4kContractDto::fixedRewards, P4kContractReconciler::fixedReward),
                  reward -> reward.withP4kValueOrigin(null)),
              Fact.entries(
                  "location_queries",
                  GameContract::getLocationQueries,
                  GameContract::setLocationQueries,
                  P4kContractDto::locationQueries,
                  query -> query.withOrigin(null)),
              Fact.entries(
                  "location_prerequisites",
                  GameContract::getLocationPrerequisites,
                  GameContract::setLocationPrerequisites,
                  P4kContractDto::locationPrerequisites,
                  prerequisite -> prerequisite.withOrigin(null))));

  /** The game texts, English only (REQ-P4K-033). */
  private static final List<TextColumn> TEXT_COLUMNS =
      List.of(
          new TextColumn(
              "title", GameContract::getTitle, GameContract::setTitle, P4kContractDto::title),
          new TextColumn(
              "description",
              GameContract::getDescription,
              GameContract::setDescription,
              P4kContractDto::description),
          new TextColumn(
              "mission_type",
              GameContract::getMissionType,
              GameContract::setMissionType,
              P4kContractDto::missionType),
          new TextColumn(
              "contractor",
              GameContract::getContractor,
              GameContract::setContractor,
              P4kContractDto::contractor));

  private final GameContractRepository contractRepository;

  /**
   * Reconciles every contract.
   *
   * @param records the catalogue's contracts and sub contracts
   * @param context the run
   */
  void reconcile(@NotNull List<P4kContractDto> records, @NotNull P4kImportContext context) {
    new P4kGuidRows<>(P4kKind.CONTRACT, DEBUG_NAME, contractRepository)
        .reconcile(
            records,
            GameContract::new,
            (record, row, writer) -> {
              COLUMNS.mirror(record, row, writer);
              RULE_COLUMNS.mirror(record, row, writer);
              LISTS.mirror(record, row, writer);
              TEXT_COLUMNS.forEach(column -> column.write(record, row, writer));
            },
            P4kContractReconciler::attest,
            context);
  }

  /**
   * Attests, in an APPLY, the origins of a contract's columns.
   *
   * @param pending the contract of the run
   */
  private static void attest(@NotNull P4kGuidRows.Pending<P4kContractDto, GameContract> pending) {
    pending.attest(COLUMNS);
    pending.attest(RULE_COLUMNS);
    pending.attest(LISTS);
    if (pending.context().isApply()) {
      GameContract row = pending.row();
      P4kValueOrigins origins = row.getP4kValueOrigins();
      for (TextColumn column : TEXT_COLUMNS) {
        origins = column.confirm(origins, pending.record(), row);
      }
      row.setP4kValueOrigins(origins);
    }
  }

  /**
   * Reads a list of the catalogue in its stored form.
   *
   * @param stated reads the catalogue's list
   * @param conversion turns an entry into its stored form
   * @param <T> the catalogue's entry type
   * @param <S> the stored entry type
   * @return reads the list in the catalogue's order, or its gap
   */
  @NotNull
  private static <T, S> Function<P4kContractDto, P4kSourced<List<S>>> each(
      @NotNull Function<P4kContractDto, P4kSourced<List<T>>> stated,
      @NotNull Function<T, S> conversion) {
    return record -> stated.apply(record).map(list -> list.stream().map(conversion).toList());
  }

  /**
   * Turns a catalogue blueprint reward into its stored form.
   *
   * @param reward the catalogue's reward
   * @return the stored reward
   */
  @NotNull
  private static GameContractBlueprintReward blueprintReward(
      P4kContractDto.@NotNull BlueprintReward reward) {
    return new GameContractBlueprintReward(
        P4kGuids.parse(reward.poolGuid()), reward.source(), reward.chance(), reward.origin());
  }

  /**
   * Turns a catalogue reputation gain into its stored form.
   *
   * @param gain the catalogue's gain
   * @return the stored gain
   */
  @NotNull
  private static GameContractReputationGain reputationGain(
      P4kContractDto.@NotNull ReputationGain gain) {
    return new GameContractReputationGain(
        P4kGuids.parse(gain.factionReputationGuid()),
        P4kGuids.parse(gain.scopeGuid()),
        gain.amount(),
        gain.origin());
  }

  /**
   * Turns a catalogue standing requirement into its stored form.
   *
   * @param requirement the catalogue's requirement
   * @return the stored requirement
   */
  @NotNull
  private static GameContractStandingRequirement standingRequirement(
      P4kContractDto.@NotNull StandingRequirement requirement) {
    return new GameContractStandingRequirement(
        requirement.level(),
        requirement.exclude(),
        requirement.includePrerequisiteWhenSharing(),
        P4kGuids.parse(requirement.factionReputationGuid()),
        P4kGuids.parse(requirement.scopeGuid()),
        P4kGuids.parse(requirement.minStandingGuid()),
        P4kGuids.parse(requirement.maxStandingGuid()),
        requirement.origin());
  }

  /**
   * Turns a catalogue fixed reward into its stored form.
   *
   * @param reward the catalogue's reward
   * @return the stored reward
   */
  @NotNull
  private static GameContractFixedReward fixedReward(P4kContractDto.@NotNull FixedReward reward) {
    return new GameContractFixedReward(
        reward.currency(), reward.amount(), reward.max(), reward.plusBonuses(), reward.origin());
  }

  /**
   * Turns a catalogue place into its stored form; its name is written in English.
   *
   * @param place the catalogue's place
   * @return the stored place
   */
  @NotNull
  private static GameContractPlace place(@NotNull P4kContractDto.Place place) {
    return new GameContractPlace(
        P4kGuids.parse(place.starmapObjectGuid()),
        place.objectType(),
        P4kLocalisedText.enOf(place.name()),
        place.origin().and(P4kLocalisedText.originOf(place.name())));
  }

  /**
   * Describes a GUID column whose catalogue value is a GUID text.
   *
   * @param name the column name
   * @param stored reads the column
   * @param setter writes the column
   * @param stated reads the catalogue's GUID text
   * @return the column
   */
  @NotNull
  private static Fact<P4kContractDto, GameContract, UUID> uuid(
      @NotNull String name,
      @NotNull Function<GameContract, UUID> stored,
      @NotNull BiConsumer<GameContract, UUID> setter,
      @NotNull Function<P4kContractDto, P4kSourced<String>> stated) {
    return new Fact<>(name, stored, setter, record -> stated.apply(record).map(P4kGuids::parse));
  }

  /**
   * Describes the value column and the layer column of a layered rule.
   *
   * @param name the value column's name; the layer column adds {@code _layer}
   * @param value reads the value column
   * @param setValue writes the value column
   * @param layer reads the layer column
   * @param setLayer writes the layer column
   * @param stated reads the catalogue's layered rule
   * @param <V> the value type
   * @return the two columns
   */
  @NotNull
  private static <V> List<Fact<P4kContractDto, GameContract, ?>> layered(
      @NotNull String name,
      @NotNull Function<GameContract, V> value,
      @NotNull BiConsumer<GameContract, V> setValue,
      @NotNull Function<GameContract, String> layer,
      @NotNull BiConsumer<GameContract, String> setLayer,
      @NotNull Function<P4kContractDto, Layered<V>> stated) {
    return List.of(
        new Fact<>(name, value, setValue, record -> stated.apply(record).value()),
        new Fact<>(name + "_layer", layer, setLayer, record -> stated.apply(record).layer()));
  }

  /**
   * A game-text column the catalogue leads, in English (REQ-P4K-033).
   *
   * @param name the column name, also the report column
   * @param stored reads the column
   * @param setter writes the column
   * @param stated reads the catalogue's text
   */
  private record TextColumn(
      @NotNull String name,
      @NotNull Function<GameContract, String> stored,
      @NotNull BiConsumer<GameContract, String> setter,
      @NotNull Function<P4kContractDto, P4kLocalisedText> stated) {

    /**
     * Writes the catalogue's English text; a text the catalogue lacks keeps the stored one, and one
     * it cannot give is reported.
     *
     * @param record the catalogue's contract
     * @param row the row
     * @param writer writes and logs the column
     */
    void write(
        @NotNull P4kContractDto record, @NotNull GameContract row, @NotNull P4kRowWriter writer) {
      writer.leadGameText(
          name,
          stored.apply(row),
          P4kLocalisedText.enOf(stated.apply(record)),
          value -> setter.accept(row, value));
      writer.reportUnreadable(name, stated.apply(record));
    }

    /**
     * Attests the column's origin when it holds the catalogue's text.
     *
     * @param origins the row's origins so far
     * @param record the catalogue's contract
     * @param row the row
     * @return the origins with the column attested or withdrawn
     */
    @NotNull
    P4kValueOrigins confirm(
        @NotNull P4kValueOrigins origins,
        @NotNull P4kContractDto record,
        @NotNull GameContract row) {
      P4kLocalisedText text = stated.apply(record);
      return origins.confirm(
          name, stored.apply(row), P4kLocalisedText.enOf(text), P4kLocalisedText.originOf(text));
    }
  }
}
