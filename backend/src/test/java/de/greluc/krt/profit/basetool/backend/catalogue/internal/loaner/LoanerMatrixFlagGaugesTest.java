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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * {@code basetool_loaner_matrix_flags{kind}} counts the confirmed loaner texts that rest, the
 * resting pairs and the flagged pair overrides (REQ-HANGAR-027, REQ-HANGAR-038, REQ-OBS-011).
 */
class LoanerMatrixFlagGaugesTest {

  @Test
  void theGaugeStartsAtZeroAndCountsTheRestingLoanerTexts() {
    ShipType flightReady = shipType(UUID.randomUUID());
    ShipType retired = shipType(UUID.randomUUID());
    retired.setP4kDeletedAt(Instant.parse("2026-11-20T08:00:00Z"));
    ShipType notInGame = shipType(null);
    LoanerMatrixTextRepository texts = mock(LoanerMatrixTextRepository.class);
    when(texts.findByKindAndResolution(LoanerTextKind.LOANER, LoanerTextResolution.CONFIRMED))
        .thenReturn(
            List.of(
                confirmed(flightReady),
                confirmed(retired),
                confirmed(notInGame),
                confirmed(flightReady, notInGame)));
    ShipTypeRepository shipTypes = mock(ShipTypeRepository.class);
    when(shipTypes.findAllById(anyCollection()))
        .thenReturn(List.of(flightReady, retired, notInGame));
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    LoanerMatrixFlagGauges gauges =
        new LoanerMatrixFlagGauges(texts, shipTypes, mock(LoanerPairsService.class));

    gauges.register(registry);
    Gauge gauge =
        registry
            .get(CatalogueMetricNames.LOANER_MATRIX_FLAGS)
            .tag(MetricNames.TAG_KIND, CatalogueMetricNames.LOANER_FLAG_MAPPING_RESTING)
            .gauge();
    assertThat(gauge.value()).isZero();

    gauges.sample();

    assertThat(gauge.value()).isEqualTo(3.0);
  }

  @Test
  void thePairKindsCountTheRestingPairsAndTheFlaggedOverrides() {
    LoanerPairsService pairs = mock(LoanerPairsService.class);
    when(pairs.grantingTypes())
        .thenReturn(
            List.of(
                granting(
                    pair(LoanerPairFlag.LOANER_NOT_FLIGHT_READY),
                    pair(
                        LoanerPairFlag.COVERED_BY_ARTICLE,
                        LoanerPairFlag.GRANTING_NOT_CONCEPT_SHIP),
                    pair()),
                granting(
                    pair(LoanerPairFlag.NO_LONGER_APPLIES),
                    pair(LoanerPairFlag.NO_LONGER_APPLIES_AFTER_WAITING),
                    pair(LoanerPairFlag.COVERED_BY_ARTICLE))));
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    LoanerMatrixFlagGauges gauges =
        new LoanerMatrixFlagGauges(
            mock(LoanerMatrixTextRepository.class), mock(ShipTypeRepository.class), pairs);
    gauges.register(registry);

    gauges.sample();

    assertThat(kind(registry, CatalogueMetricNames.LOANER_FLAG_PAIR_RESTING)).isEqualTo(2.0);
    assertThat(kind(registry, CatalogueMetricNames.LOANER_FLAG_OVERRIDE_COVERED)).isEqualTo(2.0);
    assertThat(kind(registry, CatalogueMetricNames.LOANER_FLAG_OVERRIDE_NO_LONGER_APPLIES))
        .isEqualTo(2.0);
    assertThat(kind(registry, CatalogueMetricNames.LOANER_FLAG_MAPPING_RESTING)).isZero();
  }

  private static double kind(SimpleMeterRegistry registry, String kind) {
    return registry
        .get(CatalogueMetricNames.LOANER_MATRIX_FLAGS)
        .tag(MetricNames.TAG_KIND, kind)
        .gauge()
        .value();
  }

  private static LoanerGrantingTypeDto granting(LoanerPairDto... pairs) {
    return new LoanerGrantingTypeDto(
        new LoanerTypeDto(UUID.randomUUID(), "Granting", ShipTypeStatus.CONCEPT_SHIP),
        0,
        true,
        List.of(pairs));
  }

  private static LoanerPairDto pair(LoanerPairFlag... flags) {
    return new LoanerPairDto(
        new LoanerTypeDto(UUID.randomUUID(), "Loaner", ShipTypeStatus.FLIGHT_READY),
        LoanerPairSource.ARTICLE,
        LoanerPairSetting.AUTOMATIC,
        null,
        flags.length == 0,
        List.of(flags));
  }

  private static ShipType shipType(UUID p4kUuid) {
    ShipType shipType = new ShipType();
    shipType.setId(UUID.randomUUID());
    shipType.setName("Gauge type " + shipType.getId());
    shipType.setP4kUuid(p4kUuid);
    return shipType;
  }

  private static LoanerMatrixText confirmed(ShipType... mapped) {
    LoanerMatrixText text = LoanerMatrixText.open(LoanerTextKind.LOANER, "Gauge text");
    text.confirm(List.of(mapped).stream().map(ShipType::getId).toList());
    return text;
  }
}
