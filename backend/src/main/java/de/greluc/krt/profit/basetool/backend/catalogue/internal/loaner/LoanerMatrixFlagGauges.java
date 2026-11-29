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
 * fresh on every sample (REQ-HANGAR-027, REQ-OBS-011). The kind {@code mapping_resting} counts the
 * confirmed loaner texts that rest. It has no alert: a resting mapping is a state for an
 * administrator to look at, not an outage.
 */
@Component
@RequiredArgsConstructor
public class LoanerMatrixFlagGauges implements BusinessGaugeSource {

  private final LoanerMatrixTextRepository texts;
  private final ShipTypeRepository shipTypes;

  private final AtomicLong restingMappings = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    Gauge.builder(
            CatalogueMetricNames.LOANER_MATRIX_FLAGS, restingMappings, AtomicLong::doubleValue)
        .tag(MetricNames.TAG_KIND, CatalogueMetricNames.LOANER_FLAG_MAPPING_RESTING)
        .register(registry);
  }

  @Override
  public void sample() {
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
