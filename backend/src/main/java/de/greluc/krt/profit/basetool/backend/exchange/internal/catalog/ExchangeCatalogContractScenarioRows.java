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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractScenarioFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogContractScenarioTierDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogPoolLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code contract-scenarios} (REQ-CATX-022): one row per contract
 * scenario with every reward tier in the catalogue's order; the public variant carries a tier only
 * when the unencrypted game data attests it, and only scenarios with at least one such value or
 * tier. Each variant marks the corrected values it delivers (REQ-CATX-015).
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogContractScenarioRows implements ExchangeCatalogRowSource {

  /** Orders the scenarios by their id's text. */
  private static final Comparator<CatalogueContractScenarioFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueContractReader reader;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.CONTRACT_SCENARIOS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueContractScenarioFacts> sorted = new ArrayList<>(reader.allScenarios());
    sorted.sort(BY_ID_TEXT);
    Map<UUID, List<CatalogueCorrection>> byRecord =
        corrections.appliedCorrections(CatalogueCorrectionReader.Kind.CONTRACT_SCENARIO);
    return switch (variant) {
      case MEMBER -> sorted.stream().map(row -> memberRow(row, byRecord)).toList();
      case PUBLIC ->
          sorted.stream().map(row -> publicRow(row, byRecord)).flatMap(Optional::stream).toList();
    };
  }

  /**
   * Maps a scenario to its member row, every tier whatever its origin.
   *
   * @param scenario the scenario
   * @param byRecord the scenario records' corrections by GUID
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogContractScenarioDto memberRow(
      @NotNull CatalogueContractScenarioFacts scenario,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(scenario);
    ExchangeCatalogRetiredDto retired = state.retired();
    List<Integer> delivered = IntStream.range(0, scenario.tiers().size()).boxed().toList();
    return new ExchangeCatalogContractScenarioDto(
        scenario.id(),
        scenario.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        scenario.className().value(),
        scenario.recordPath().value(),
        tiers(scenario, delivered),
        ExchangeCatalogCorrections.member(
            ExchangeCatalogCorrections.of(byRecord, scenario.p4kUuid(), scenario.p4kDeletedAt()),
            new ExchangeCatalogContractScenarioPlacement(scenario, delivered, false)));
  }

  /**
   * Maps a scenario to its public row: none for a scenario a review hid, or without a single
   * unencrypted value or tier. The correction markers never make a row public.
   *
   * @param scenario the scenario
   * @param byRecord the scenario records' corrections by GUID
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogContractScenarioPublicDto> publicRow(
      @NotNull CatalogueContractScenarioFacts scenario,
      @NotNull Map<UUID, List<CatalogueCorrection>> byRecord) {
    ExchangeCatalogRowState state = stateOf(scenario);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    List<Integer> delivered =
        IntStream.range(0, scenario.tiers().size())
            .filter(index -> scenario.tiers().get(index).origin() == P4kValueOrigin.UNENCRYPTED)
            .boxed()
            .toList();
    if (delivered.isEmpty()
        && !scenario.className().unencrypted()
        && !scenario.recordPath().unencrypted()) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogContractScenarioPublicDto(
            scenario.id(),
            scenario.p4kUuid(),
            state.retired(),
            scenario.className().unencryptedValue(),
            scenario.recordPath().unencryptedValue(),
            tiers(scenario, delivered),
            ExchangeCatalogCorrections.publicOf(
                ExchangeCatalogCorrections.of(
                    byRecord, scenario.p4kUuid(), scenario.p4kDeletedAt()),
                new ExchangeCatalogContractScenarioPlacement(scenario, delivered, true))));
  }

  /**
   * Maps the delivered tiers.
   *
   * @param scenario the scenario
   * @param delivered the tier indices the row delivers
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogContractScenarioTierDto> tiers(
      @NotNull CatalogueContractScenarioFacts scenario, @NotNull List<Integer> delivered) {
    return delivered.stream()
        .map(index -> {
          CatalogueContractScenarioFacts.Tier tier = scenario.tiers().get(index);
          return new ExchangeCatalogContractScenarioTierDto(
              tier.factionIndex(),
              tier.gameFactionGuid(),
              tier.factionId(),
              tier.factionGuid(),
              tier.pointsAsPercent(),
              tier.progressionIndex(),
              tier.completionType(),
              tier.minMultiplierThreshold(),
              tier.tierIndex(),
              tier.minPoints(),
              tier.globalPointsMultiplier(),
              tier.badgeToAward(),
              tier.blueprintPools().stream()
                  .map(pool -> new ExchangeCatalogPoolLinkDto(pool.id(), pool.guid()))
                  .toList());
        })
        .toList();
  }

  /**
   * Derives a scenario's source state; only the P4K knows a scenario.
   *
   * @param scenario the scenario
   * @return its state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueContractScenarioFacts scenario) {
    return new ExchangeCatalogRowState(
        true, scenario.p4kHiddenAt(), scenario.p4kDeletedAt(), false, null, null);
  }
}
