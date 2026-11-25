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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The gauge {@code basetool_catalogue_concept_overrides_contradicted}: the ship types whose
 * concept-ship override contradicts their sources (REQ-P4K-081, REQ-OBS-022), read fresh on every
 * sample. It has no alert; the override is the administrator's deliberate decision.
 */
@Component
@RequiredArgsConstructor
public class ConceptOverrideBusinessGauges implements BusinessGaugeSource {

  private final ShipTypeRepository shipTypeRepository;

  private final AtomicLong contradicted = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    Gauge.builder(
            CatalogueMetricNames.CATALOGUE_CONCEPT_OVERRIDES_CONTRADICTED,
            contradicted,
            AtomicLong::doubleValue)
        .register(registry);
  }

  @Override
  public void sample() {
    contradicted.set(
        shipTypeRepository.findWithForcedConceptOverride().stream()
            .filter(ConceptShips::contradictsSources)
            .count());
  }
}
