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
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * {@code basetool_loaner_matrix_flags{kind="mapping_resting"}} counts the confirmed loaner texts
 * that rest (REQ-HANGAR-027, REQ-OBS-011).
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
    LoanerMatrixFlagGauges gauges = new LoanerMatrixFlagGauges(texts, shipTypes);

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
