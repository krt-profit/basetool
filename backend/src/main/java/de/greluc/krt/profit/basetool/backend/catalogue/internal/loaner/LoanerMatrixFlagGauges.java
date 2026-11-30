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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The gauge {@code basetool_loaner_matrix_flags}: the states the page „Loaner-Matrix" flags, read
 * fresh on every sample (REQ-HANGAR-027, REQ-HANGAR-038, REQ-OBS-011). The kind {@code
 * mapping_resting} counts the confirmed loaner texts that rest, {@code pair_resting} the pairs in
 * force on the tab „Paare" that rest, {@code override_covered} the overrides the article covers by
 * now and {@code override_no_longer_applies} the switched-off pairs the applied or the waiting
 * revision no longer names. It has no alert: a flagged state is for an administrator to look at,
 * not an outage.
 */
@Component
@RequiredArgsConstructor
public class LoanerMatrixFlagGauges implements BusinessGaugeSource {

  private final LoanerMatrixTextRepository texts;
  private final ShipTypeRepository shipTypes;
  private final LoanerPairsService pairs;

  private final AtomicLong restingMappings = new AtomicLong();
  private final AtomicLong restingPairs = new AtomicLong();
  private final AtomicLong coveredOverrides = new AtomicLong();
  private final AtomicLong lapsedOverrides = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    registerKind(registry, CatalogueMetricNames.LOANER_FLAG_MAPPING_RESTING, restingMappings);
    registerKind(registry, CatalogueMetricNames.LOANER_FLAG_PAIR_RESTING, restingPairs);
    registerKind(registry, CatalogueMetricNames.LOANER_FLAG_OVERRIDE_COVERED, coveredOverrides);
    registerKind(
        registry, CatalogueMetricNames.LOANER_FLAG_OVERRIDE_NO_LONGER_APPLIES, lapsedOverrides);
  }

  @Override
  public void sample() {
    sampleMappings();
    List<LoanerPairDto> listed =
        pairs.grantingTypes().stream().flatMap(type -> type.pairs().stream()).toList();
    restingPairs.set(
        listed.stream()
            .filter(pair -> pair.flags().stream().anyMatch(LoanerPairFlag::rests))
            .count());
    coveredOverrides.set(count(listed, LoanerPairFlag.COVERED_BY_ARTICLE));
    lapsedOverrides.set(
        count(listed, LoanerPairFlag.NO_LONGER_APPLIES)
            + count(listed, LoanerPairFlag.NO_LONGER_APPLIES_AFTER_WAITING));
  }

  /**
   * Registers one kind's series.
   *
   * @param registry the registry the series joins
   * @param kind the {@code kind} label
   * @param value the value the series reads
   */
  private static void registerKind(
      @NotNull MeterRegistry registry, @NotNull String kind, @NotNull AtomicLong value) {
    Gauge.builder(CatalogueMetricNames.LOANER_MATRIX_FLAGS, value, AtomicLong::doubleValue)
        .tag(MetricNames.TAG_KIND, kind)
        .register(registry);
  }

  /**
   * Counts the pairs carrying a flag.
   *
   * @param listed the pairs of the tab „Paare"
   * @param flag the flag the pairs are counted by
   * @return how many carry it
   */
  private static long count(@NotNull List<LoanerPairDto> listed, @NotNull LoanerPairFlag flag) {
    return listed.stream().filter(pair -> pair.flags().contains(flag)).count();
  }

  /** Counts the confirmed loaner texts that rest. */
  private void sampleMappings() {
    List<LoanerMatrixText> confirmed =
        texts.findByKindAndResolution(LoanerTextKind.LOANER, LoanerTextResolution.CONFIRMED);
    Set<UUID> mapped =
        confirmed.stream()
            .flatMap(text -> text.getShipTypeIds().stream())
            .collect(Collectors.toSet());
    Map<UUID, ShipType> byId =
        mapped.isEmpty()
            ? Map.of()
            : shipTypes.findAllById(mapped).stream()
                .collect(Collectors.toMap(ShipType::getId, Function.identity()));
    restingMappings.set(
        confirmed.stream()
            .filter(text -> LoanerTextStatuses.status(text, byId) == LoanerTextStatus.RESTING)
            .count());
  }
}
