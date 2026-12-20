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
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's contracts and sub contracts (REQ-P4K-109): each is matched by its own P4K
 * GUID or added, every column mirrors the catalogue, and the lists replace the stored ones. An
 * unreleased contract is stored too, its release flags kept as facts.
 */
@Component
@RequiredArgsConstructor
public class P4kContractReconciler {

  /** The report column of the debug name. */
  static final String DEBUG_NAME = "debug_name";

  /** The columns the catalogue states as single values, in report order. */
  private static final List<Column<?>> COLUMNS =
      List.of(
          new Column<>(
              DEBUG_NAME,
              GameContract::getDebugName,
              GameContract::setDebugName,
              r -> P4kSourced.of(r.debugName(), r.identityOrigin())),
          new Column<>(
              "contract_guid",
              GameContract::getContractGuid,
              GameContract::setContractGuid,
              r -> P4kSourced.of(P4kGuids.parse(r.contractGuid()), r.identityOrigin())),
          new Column<>(
              "sub_contract_guid",
              GameContract::getSubContractGuid,
              GameContract::setSubContractGuid,
              r -> P4kSourced.of(P4kGuids.parse(r.subContractGuid()), r.identityOrigin())),
          new Column<>(
              "handler",
              GameContract::getHandler,
              GameContract::setHandler,
              P4kContractDto::handler),
          uuid(
              "generator_guid",
              GameContract::getGeneratorGuid,
              GameContract::setGeneratorGuid,
              P4kContractDto::generatorGuid),
          new Column<>(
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
          new Column<>(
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
          new Column<>(
              "not_for_release",
              GameContract::getNotForRelease,
              GameContract::setNotForRelease,
              r -> r.release().notForRelease()),
          new Column<>(
              "work_in_progress",
              GameContract::getWorkInProgress,
              GameContract::setWorkInProgress,
              r -> r.release().workInProgress()),
          new Column<>(
              "handler_not_for_release",
              GameContract::getHandlerNotForRelease,
              GameContract::setHandlerNotForRelease,
              r -> r.release().handlerNotForRelease()),
          new Column<>(
              "handler_work_in_progress",
              GameContract::getHandlerWorkInProgress,
              GameContract::setHandlerWorkInProgress,
              r -> r.release().handlerWorkInProgress()),
          new Column<>(
              "has_personal_cooldown",
              GameContract::getHasPersonalCooldown,
              GameContract::setHasPersonalCooldown,
              r -> r.cooldowns().hasPersonalCooldown()),
          new Column<>(
              "personal_cooldown_time",
              GameContract::getPersonalCooldownTime,
              GameContract::setPersonalCooldownTime,
              r -> r.cooldowns().personalCooldownTime()),
          new Column<>(
              "personal_cooldown_time_variation",
              GameContract::getPersonalCooldownTimeVariation,
              GameContract::setPersonalCooldownTimeVariation,
              r -> r.cooldowns().personalCooldownTimeVariation()),
          new Column<>(
              "abandoned_cooldown_time",
              GameContract::getAbandonedCooldownTime,
              GameContract::setAbandonedCooldownTime,
              r -> r.cooldowns().abandonedCooldownTime()),
          new Column<>(
              "abandoned_cooldown_time_variation",
              GameContract::getAbandonedCooldownTimeVariation,
              GameContract::setAbandonedCooldownTimeVariation,
              r -> r.cooldowns().abandonedCooldownTimeVariation()),
          new Column<>(
              "cooldown_layer",
              GameContract::getCooldownLayer,
              GameContract::setCooldownLayer,
              r -> r.cooldowns().layer()),
          new Column<>(
              "time_to_complete",
              GameContract::getTimeToComplete,
              GameContract::setTimeToComplete,
              P4kContractDto::timeToComplete),
          new Column<>(
              "buy_in_amount",
              GameContract::getBuyInAmount,
              GameContract::setBuyInAmount,
              P4kContractDto::buyInAmount),
          new Column<>(
              "offer_broker_fallback",
              GameContract::getOfferBrokerFallback,
              GameContract::setOfferBrokerFallback,
              r -> r.offer().brokerFallback()));

  /** The layered rules, each stored as a value column and a layer column. */
  private static final List<Column<?>> RULE_COLUMNS =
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
          .flatMap(List::stream)
          .toList();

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
    new P4kGuidRows<>(P4kKind.CONTRACT, contractRepository)
        .reconcile(
            records,
            GameContract::new,
            (record, row, writer) -> {
              COLUMNS.forEach(column -> column.write(record, row, writer));
              RULE_COLUMNS.forEach(column -> column.write(record, row, writer));
              TEXT_COLUMNS.forEach(column -> column.write(record, row, writer));
            },
            P4kContractReconciler::linkLists,
            context);
  }

  /**
   * Sets a contract's lists and, in an APPLY, attests the origins of its columns.
   *
   * @param pending the contract of the run
   */
  private static void linkLists(
      @NotNull P4kGuidRows.Pending<P4kContractDto, GameContract> pending) {
    GameContract row = pending.row();
    P4kContractDto record = pending.record();
    pending.links(
        "pickup_places",
        row.getPickupPlaces(),
        record.pickupPlaces().stream().map(P4kContractReconciler::place).toList(),
        row::setPickupPlaces);
    pending.links(
        "offer_places",
        row.getOfferPlaces(),
        record.offer().places().stream().map(P4kContractReconciler::place).toList(),
        row::setOfferPlaces);
    pending.links(
        "offer_locality_guids",
        row.getOfferLocalityGuids(),
        record.offer().localityGuids().stream().map(P4kGuids::parse).toList(),
        row::setOfferLocalityGuids);
    pending.links(
        "blueprint_rewards",
        row.getBlueprintRewards(),
        record.blueprintRewards().stream()
            .map(reward ->
                new GameContractBlueprintReward(
                    P4kGuids.parse(reward.poolGuid()),
                    reward.source(),
                    reward.chance(),
                    reward.origin()))
            .toList(),
        row::setBlueprintRewards);
    pending.links(
        "reputation_gains",
        row.getReputationGains(),
        record.reputationGains().stream()
            .map(gain ->
                new GameContractReputationGain(
                    P4kGuids.parse(gain.factionReputationGuid()),
                    P4kGuids.parse(gain.scopeGuid()),
                    gain.amount(),
                    gain.origin()))
            .toList(),
        row::setReputationGains);
    pending.links(
        "standing_requirements",
        row.getStandingRequirements(),
        record.standingRequirements().stream()
            .map(requirement ->
                new GameContractStandingRequirement(
                    requirement.level(),
                    requirement.exclude(),
                    requirement.includePrerequisiteWhenSharing(),
                    P4kGuids.parse(requirement.factionReputationGuid()),
                    P4kGuids.parse(requirement.scopeGuid()),
                    P4kGuids.parse(requirement.minStandingGuid()),
                    P4kGuids.parse(requirement.maxStandingGuid()),
                    requirement.origin()))
            .toList(),
        row::setStandingRequirements);
    pending.links(
        "fixed_rewards",
        row.getFixedRewards(),
        record.fixedRewards().stream()
            .map(reward ->
                new GameContractFixedReward(
                    reward.currency(),
                    reward.amount(),
                    reward.max(),
                    reward.plusBonuses(),
                    reward.origin()))
            .toList(),
        row::setFixedRewards);
    pending.links(
        "location_queries",
        row.getLocationQueries(),
        record.locationQueries(),
        row::setLocationQueries);
    pending.links(
        "location_prerequisites",
        row.getLocationPrerequisites(),
        record.locationPrerequisites(),
        row::setLocationPrerequisites);
    if (pending.context().isApply()) {
      P4kValueOrigins origins = row.getP4kValueOrigins();
      for (Column<?> column : COLUMNS) {
        origins = column.confirm(origins, record, row);
      }
      for (Column<?> column : RULE_COLUMNS) {
        origins = column.confirm(origins, record, row);
      }
      for (TextColumn column : TEXT_COLUMNS) {
        origins = column.confirm(origins, record, row);
      }
      row.setP4kValueOrigins(origins);
    }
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
  private static Column<UUID> uuid(
      @NotNull String name,
      @NotNull Function<GameContract, UUID> stored,
      @NotNull BiConsumer<GameContract, UUID> setter,
      @NotNull Function<P4kContractDto, P4kSourced<String>> stated) {
    return new Column<>(
        name,
        stored,
        setter,
        record -> {
          P4kSourced<String> guid = stated.apply(record);
          return P4kSourced.of(P4kGuids.parse(guid.value()), guid.origin());
        });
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
  private static <V> List<Column<?>> layered(
      @NotNull String name,
      @NotNull Function<GameContract, V> value,
      @NotNull BiConsumer<GameContract, V> setValue,
      @NotNull Function<GameContract, String> layer,
      @NotNull BiConsumer<GameContract, String> setLayer,
      @NotNull Function<P4kContractDto, Layered<V>> stated) {
    return List.of(
        new Column<>(name, value, setValue, record -> stated.apply(record).value()),
        new Column<>(name + "_layer", layer, setLayer, record -> stated.apply(record).layer()));
  }

  /**
   * A column the catalogue mirrors, with the value and origin the catalogue states for it.
   *
   * @param name the column name, also the report column
   * @param stored reads the column
   * @param setter writes the column
   * @param stated reads the catalogue's value with its origin
   * @param <V> the value type
   */
  private record Column<V>(
      @NotNull String name,
      @NotNull Function<GameContract, V> stored,
      @NotNull BiConsumer<GameContract, V> setter,
      @NotNull Function<P4kContractDto, P4kSourced<V>> stated) {

    /**
     * Mirrors the catalogue's value into the column, a {@code null} included.
     *
     * @param record the catalogue's contract
     * @param row the row
     * @param writer writes and logs the column
     */
    void write(
        @NotNull P4kContractDto record, @NotNull GameContract row, @NotNull P4kRowWriter writer) {
      writer.mirror(
          name,
          stored.apply(row),
          stated.apply(record).value(),
          value -> setter.accept(row, value));
    }

    /**
     * Attests the column's origin when it holds the catalogue's value.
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
      P4kSourced<V> value = stated.apply(record);
      return origins.confirm(name, stored.apply(row), value.value(), value.origin());
    }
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
     * Writes the catalogue's English text; a text the catalogue lacks keeps the stored one.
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
