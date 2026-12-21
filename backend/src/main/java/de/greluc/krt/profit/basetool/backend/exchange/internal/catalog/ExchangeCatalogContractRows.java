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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractBlueprintRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractCooldownsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractCountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFixedRewardDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractFlagDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationPrerequisiteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractLocationQueryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractOfferDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractOfferPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPlacePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractReleaseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractReputationGainDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractRulesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractStandingRequirementDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code contracts} (REQ-CATX-021): one row per contract and sub
 * contract. The member variant adds the English display names (ADR-0468); the public variant
 * carries a value or list entry only when the unencrypted game data attests it, and only rows with
 * at least one such value or entry. Each variant marks the corrected values it delivers
 * (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogContractRows implements ExchangeCatalogRowSource {

  /** Orders the contracts by their id's text. */
  private static final Comparator<CatalogueContractFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  /** The texts of a contract the display-name reader holds none for. */
  private static final CatalogueDisplayNameReader.ContractTexts NO_TEXTS =
      new CatalogueDisplayNameReader.ContractTexts(null, null, null, List.of(), List.of());

  private final CatalogueContractReader reader;
  private final CatalogueDisplayNameReader names;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.CONTRACTS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueContractFacts> sorted = new ArrayList<>(reader.allContracts());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.CONTRACT);
    return switch (variant) {
      case MEMBER -> {
        Map<UUID, CatalogueDisplayNameReader.ContractTexts> texts = names.contractTexts();
        yield sorted.stream()
            .map(row -> memberRow(row, texts.getOrDefault(row.p4kUuid(), NO_TEXTS), byRecord))
            .toList();
      }
      case PUBLIC ->
          sorted.stream().map(row -> publicRow(row, byRecord)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a contract to its member row, every value and list entry whatever its origin, with its
   * English display names.
   *
   * @param contract the contract
   * @param texts the contract's English texts
   * @param byRecord the contract records' corrections by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogContractDto memberRow(
      @NotNull CatalogueContractFacts contract,
      @NotNull CatalogueDisplayNameReader.ContractTexts texts,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(contract);
    ExchangeCatalogRetiredDto retired = state.retired();
    View view = View.member(contract);
    return new ExchangeCatalogContractDto(
        contract.id(),
        contract.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        view.value(contract.contractGuid()),
        view.value(contract.subContractGuid()),
        view.value(contract.debugName()),
        texts.title(),
        texts.contractor(),
        texts.missionType(),
        view.value(contract.handler()),
        view.value(contract.generatorGuid()),
        view.value(contract.generatorRecordPath()),
        view.value(contract.templateGuid()),
        view.value(contract.brokerEntryGuid()),
        view.value(contract.missionTypeGuid()),
        view.linkedId(contract.faction()),
        view.value(contract.faction().guid()),
        view.linkedId(contract.giverFaction()),
        view.value(contract.giverFaction().guid()),
        view.value(contract.giverFactionSource()),
        view.value(contract.minStandingGuid()),
        view.value(contract.maxStandingGuid()),
        release(contract.release(), view),
        cooldowns(contract.cooldowns(), view),
        view.value(contract.timeToComplete()),
        view.value(contract.buyInAmount()),
        rules(contract.rules(), view),
        new ExchangeCatalogContractOfferDto(
            contract.offerLocalityGuids(),
            view.value(contract.offerBrokerFallback()),
            namedPlaces(view.offerPlaces(), texts.offerPlaceNames())),
        namedPlaces(view.pickupPlaces(), texts.pickupPlaceNames()),
        rewards(view.blueprintRewards()),
        gains(view.reputationGains()),
        requirements(view.standingRequirements()),
        fixedRewards(view.fixedRewards()),
        queries(view.locationQueries()),
        prerequisites(view.locationPrerequisites()),
        ExchangeCatalogCorrections.member(
            ExchangeCatalogCorrections.of(byRecord, contract.p4kUuid(), contract.p4kDeletedAt()),
            new ExchangeCatalogContractPlacement(contract, view.publicOnly())));
  }

  /**
   * Maps a contract to its public row: none for a contract a review hid, or without a single
   * unencrypted value or list entry. The correction markers never make a row public.
   *
   * @param contract the contract
   * @param byRecord the contract records' corrections by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogContractPublicDto> publicRow(
      @NotNull CatalogueContractFacts contract,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(contract);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    View view = View.publicOf(contract);
    if (!view.anyPublic(contract)) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogContractPublicDto(
            contract.id(),
            contract.p4kUuid(),
            state.retired(),
            view.value(contract.contractGuid()),
            view.value(contract.subContractGuid()),
            view.value(contract.debugName()),
            view.value(contract.handler()),
            view.value(contract.generatorGuid()),
            view.value(contract.generatorRecordPath()),
            view.value(contract.templateGuid()),
            view.value(contract.brokerEntryGuid()),
            view.value(contract.missionTypeGuid()),
            view.linkedId(contract.faction()),
            view.value(contract.faction().guid()),
            view.linkedId(contract.giverFaction()),
            view.value(contract.giverFaction().guid()),
            view.value(contract.giverFactionSource()),
            view.value(contract.minStandingGuid()),
            view.value(contract.maxStandingGuid()),
            release(contract.release(), view),
            cooldowns(contract.cooldowns(), view),
            view.value(contract.timeToComplete()),
            view.value(contract.buyInAmount()),
            rules(contract.rules(), view),
            new ExchangeCatalogContractOfferPublicDto(
                view.value(contract.offerBrokerFallback()), places(view.offerPlaces())),
            places(view.pickupPlaces()),
            rewards(view.blueprintRewards()),
            gains(view.reputationGains()),
            requirements(view.standingRequirements()),
            fixedRewards(view.fixedRewards()),
            queries(view.locationQueries()),
            prerequisites(view.locationPrerequisites()),
            ExchangeCatalogCorrections.publicOf(
                ExchangeCatalogCorrections.of(
                    byRecord, contract.p4kUuid(), contract.p4kDeletedAt()),
                new ExchangeCatalogContractPlacement(contract, view.publicOnly()))));
  }

  /**
   * Maps the release flags.
   *
   * @param release the flags
   * @param view the variant's view
   * @return their wire form
   */
  @NotNull
  private static ExchangeCatalogContractReleaseDto release(
      @NotNull CatalogueContractFacts.Release release, @NotNull View view) {
    return new ExchangeCatalogContractReleaseDto(
        view.value(release.notForRelease()),
        view.value(release.workInProgress()),
        view.value(release.handlerNotForRelease()),
        view.value(release.handlerWorkInProgress()));
  }

  /**
   * Maps the cooldowns.
   *
   * @param cooldowns the cooldowns
   * @param view the variant's view
   * @return their wire form
   */
  @NotNull
  private static ExchangeCatalogContractCooldownsDto cooldowns(
      @NotNull CatalogueContractFacts.Cooldowns cooldowns, @NotNull View view) {
    return new ExchangeCatalogContractCooldownsDto(
        view.value(cooldowns.hasPersonalCooldown()),
        view.value(cooldowns.personalCooldownTime()),
        view.value(cooldowns.personalCooldownTimeVariation()),
        view.value(cooldowns.abandonedCooldownTime()),
        view.value(cooldowns.abandonedCooldownTimeVariation()),
        view.value(cooldowns.layer()));
  }

  /**
   * Maps the layered rules.
   *
   * @param rules the rules
   * @param view the variant's view
   * @return their wire form
   */
  @NotNull
  private static ExchangeCatalogContractRulesDto rules(
      @NotNull CatalogueContractFacts.Rules rules, @NotNull View view) {
    Function<CatalogueContractFacts.Rule<Boolean>, ExchangeCatalogContractFlagDto> flag =
        rule ->
            new ExchangeCatalogContractFlagDto(view.value(rule.value()), view.value(rule.layer()));
    CatalogueContractFacts.Rule<Integer> players = rules.maxPlayersPerInstance();
    return new ExchangeCatalogContractRulesDto(
        flag.apply(rules.canBeShared()),
        flag.apply(rules.illegal()),
        flag.apply(rules.onceOnly()),
        new ExchangeCatalogContractCountDto(
            view.value(players.value()), view.value(players.layer())),
        flag.apply(rules.availableInPrison()),
        flag.apply(rules.canReacceptAfterAbandoning()),
        flag.apply(rules.canReacceptAfterFailing()),
        flag.apply(rules.hideInMobiGlas()));
  }

  /**
   * Maps places to the member form with their English names.
   *
   * @param places the delivered places, every stored one
   * @param names the places' names in the same order, an unnamed place {@code null}
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractPlaceDto> namedPlaces(
      @NotNull List<CatalogueContractFacts.Place> places, @NotNull List<String> names) {
    return IntStream.range(0, places.size())
        .mapToObj(index ->
            new ExchangeCatalogContractPlaceDto(
                places.get(index).starmapObjectGuid(),
                places.get(index).objectType(),
                index < names.size() ? names.get(index) : null))
        .toList();
  }

  /**
   * Maps places to the public form, without names.
   *
   * @param places the delivered places
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractPlacePublicDto> places(
      @NotNull List<CatalogueContractFacts.Place> places) {
    return places.stream()
        .map(place ->
            new ExchangeCatalogContractPlacePublicDto(
                place.starmapObjectGuid(), place.objectType()))
        .toList();
  }

  /**
   * Maps location queries.
   *
   * @param queries the delivered queries
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractLocationQueryDto> queries(
      @NotNull List<CatalogueContractFacts.LocationQuery> queries) {
    return queries.stream()
        .map(query ->
            new ExchangeCatalogContractLocationQueryDto(
                query.variable(), query.placeholder(), query.level(), query.queryGuid()))
        .toList();
  }

  /**
   * Maps location prerequisites.
   *
   * @param prerequisites the delivered prerequisites
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractLocationPrerequisiteDto> prerequisites(
      @NotNull List<CatalogueContractFacts.LocationPrerequisite> prerequisites) {
    return prerequisites.stream()
        .map(prerequisite ->
            new ExchangeCatalogContractLocationPrerequisiteDto(
                prerequisite.variable(),
                prerequisite.placeholder(),
                prerequisite.level(),
                prerequisite.locationLevelType()))
        .toList();
  }

  /**
   * Maps blueprint rewards.
   *
   * @param rewards the delivered rewards
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractBlueprintRewardDto> rewards(
      @NotNull List<CatalogueContractFacts.BlueprintReward> rewards) {
    return rewards.stream()
        .map(reward ->
            new ExchangeCatalogContractBlueprintRewardDto(
                reward.poolId(), reward.poolGuid(), reward.source(), reward.chance()))
        .toList();
  }

  /**
   * Maps reputation gains.
   *
   * @param gains the delivered gains
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractReputationGainDto> gains(
      @NotNull List<CatalogueContractFacts.ReputationGain> gains) {
    return gains.stream()
        .map(gain ->
            new ExchangeCatalogContractReputationGainDto(
                gain.factionId(), gain.factionGuid(), gain.scopeGuid(), gain.amount()))
        .toList();
  }

  /**
   * Maps standing requirements.
   *
   * @param requirements the delivered requirements
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractStandingRequirementDto> requirements(
      @NotNull List<CatalogueContractFacts.StandingRequirement> requirements) {
    return requirements.stream()
        .map(requirement ->
            new ExchangeCatalogContractStandingRequirementDto(
                requirement.level(),
                requirement.exclude(),
                requirement.includePrerequisiteWhenSharing(),
                requirement.factionId(),
                requirement.factionGuid(),
                requirement.scopeGuid(),
                requirement.minStandingGuid(),
                requirement.maxStandingGuid()))
        .toList();
  }

  /**
   * Maps fixed rewards.
   *
   * @param rewards the delivered rewards
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractFixedRewardDto> fixedRewards(
      @NotNull List<CatalogueContractFacts.FixedReward> rewards) {
    return rewards.stream()
        .map(reward ->
            new ExchangeCatalogContractFixedRewardDto(
                reward.currency(), reward.amount(), reward.maxAmount(), reward.plusBonuses()))
        .toList();
  }

  /**
   * Derives a contract's source state; only the P4K knows a contract.
   *
   * @param contract the contract
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueContractFacts contract) {
    return new ExchangeCatalogRowState(
        true, contract.p4kHiddenAt(), contract.p4kDeletedAt(), false, null, null);
  }

  /**
   * What one variant delivers of a contract: every value and entry in {@code member}, only those
   * attested as unencrypted in {@code public}.
   *
   * @param publicOnly whether the view is of the public variant
   * @param offerPlaces the delivered offering places, in the catalogue's order
   * @param pickupPlaces the delivered pickup places, in the catalogue's order
   * @param blueprintRewards the delivered blueprint rewards, in the catalogue's order
   * @param reputationGains the delivered reputation gains, in the catalogue's order
   * @param standingRequirements the delivered standing requirements, in the catalogue's order
   * @param fixedRewards the delivered fixed rewards, in the catalogue's order
   * @param locationQueries the delivered location queries, in the catalogue's order
   * @param locationPrerequisites the delivered location prerequisites, in the catalogue's order
   */
  private record View(
      boolean publicOnly,
      @NotNull List<CatalogueContractFacts.Place> offerPlaces,
      @NotNull List<CatalogueContractFacts.Place> pickupPlaces,
      @NotNull List<CatalogueContractFacts.BlueprintReward> blueprintRewards,
      @NotNull List<CatalogueContractFacts.ReputationGain> reputationGains,
      @NotNull List<CatalogueContractFacts.StandingRequirement> standingRequirements,
      @NotNull List<CatalogueContractFacts.FixedReward> fixedRewards,
      @NotNull List<CatalogueContractFacts.LocationQuery> locationQueries,
      @NotNull List<CatalogueContractFacts.LocationPrerequisite> locationPrerequisites) {

    /**
     * The member view: everything the contract stores.
     *
     * @param contract the contract
     * @return the view
     */
    @NotNull
    static View member(@NotNull CatalogueContractFacts contract) {
      return new View(
          false,
          contract.offerPlaces(),
          contract.pickupPlaces(),
          contract.blueprintRewards(),
          contract.reputationGains(),
          contract.standingRequirements(),
          contract.fixedRewards(),
          contract.locationQueries(),
          contract.locationPrerequisites());
    }

    /**
     * The public view: only the list entries attested as unencrypted.
     *
     * @param contract the contract
     * @return the view
     */
    @NotNull
    static View publicOf(@NotNull CatalogueContractFacts contract) {
      return new View(
          true,
          unencrypted(contract.offerPlaces(), CatalogueContractFacts.Place::origin),
          unencrypted(contract.pickupPlaces(), CatalogueContractFacts.Place::origin),
          unencrypted(contract.blueprintRewards(), CatalogueContractFacts.BlueprintReward::origin),
          unencrypted(contract.reputationGains(), CatalogueContractFacts.ReputationGain::origin),
          unencrypted(
              contract.standingRequirements(), CatalogueContractFacts.StandingRequirement::origin),
          unencrypted(contract.fixedRewards(), CatalogueContractFacts.FixedReward::origin),
          unencrypted(contract.locationQueries(), CatalogueContractFacts.LocationQuery::origin),
          unencrypted(
              contract.locationPrerequisites(),
              CatalogueContractFacts.LocationPrerequisite::origin));
    }

    /**
     * Returns a value the view delivers.
     *
     * @param attested the value with its origin
     * @param <T> the value's type
     * @return the value, or {@code null} when the public view withholds it
     */
    @Nullable
    <T> T value(@NotNull CatalogueAttested<T> attested) {
      return publicOnly ? attested.unencryptedValue() : attested.value();
    }

    /**
     * Tells whether the view delivers a value.
     *
     * @param attested the value with its origin
     * @return {@code true} in member, or when the value is attested as unencrypted
     */
    boolean delivers(@NotNull CatalogueAttested<?> attested) {
      return !publicOnly || attested.unencrypted();
    }

    /**
     * Returns the Basetool id of a linked faction when the view delivers its GUID.
     *
     * @param link the link
     * @return the id, or {@code null}
     */
    @Nullable
    UUID linkedId(@NotNull CatalogueContractFacts.FactionLink link) {
      return delivers(link.guid()) ? link.id() : null;
    }

    /**
     * Tells whether the public view holds at least one value or list entry of the contract.
     *
     * @param contract the contract
     * @return {@code true} when the row has something public
     */
    boolean anyPublic(@NotNull CatalogueContractFacts contract) {
      boolean anyEntry =
          Stream.of(
                  offerPlaces,
                  pickupPlaces,
                  blueprintRewards,
                  reputationGains,
                  standingRequirements,
                  fixedRewards,
                  locationQueries,
                  locationPrerequisites)
              .anyMatch(list -> !list.isEmpty());
      return anyEntry || scalars(contract).anyMatch(CatalogueAttested::unencrypted);
    }

    /**
     * Lists every single value of a contract.
     *
     * @param contract the contract
     * @return the values
     */
    @NotNull
    private static Stream<CatalogueAttested<?>> scalars(@NotNull CatalogueContractFacts contract) {
      CatalogueContractFacts.Release release = contract.release();
      CatalogueContractFacts.Cooldowns cooldowns = contract.cooldowns();
      CatalogueContractFacts.Rules rules = contract.rules();
      return Stream.of(
          contract.contractGuid(),
          contract.subContractGuid(),
          contract.debugName(),
          contract.handler(),
          contract.generatorGuid(),
          contract.generatorRecordPath(),
          contract.templateGuid(),
          contract.brokerEntryGuid(),
          contract.missionTypeGuid(),
          contract.faction().guid(),
          contract.giverFaction().guid(),
          contract.giverFactionSource(),
          contract.minStandingGuid(),
          contract.maxStandingGuid(),
          release.notForRelease(),
          release.workInProgress(),
          release.handlerNotForRelease(),
          release.handlerWorkInProgress(),
          cooldowns.hasPersonalCooldown(),
          cooldowns.personalCooldownTime(),
          cooldowns.personalCooldownTimeVariation(),
          cooldowns.abandonedCooldownTime(),
          cooldowns.abandonedCooldownTimeVariation(),
          cooldowns.layer(),
          contract.timeToComplete(),
          contract.buyInAmount(),
          rules.canBeShared().value(),
          rules.illegal().value(),
          rules.onceOnly().value(),
          rules.maxPlayersPerInstance().value(),
          rules.availableInPrison().value(),
          rules.canReacceptAfterAbandoning().value(),
          rules.canReacceptAfterFailing().value(),
          rules.hideInMobiGlas().value(),
          contract.offerBrokerFallback());
    }

    /**
     * Keeps the entries attested as unencrypted.
     *
     * @param entries the entries
     * @param origin reads an entry's origin
     * @param <T> the entry type
     * @return the kept entries, in order
     */
    @NotNull
    private static <T> List<T> unencrypted(
        @NotNull List<T> entries, @NotNull Function<T, P4kValueOrigin> origin) {
      return entries.stream()
          .filter(entry -> origin.apply(entry) == P4kValueOrigin.UNENCRYPTED)
          .toList();
    }
  }
}
