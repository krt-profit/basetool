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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverrideFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * {@code basetool_catalogue_concept_overrides_contradicted} counts the overrides that contradict
 * their sources, untagged (REQ-P4K-081, REQ-OBS-022).
 */
class ConceptOverrideBusinessGaugesTest {

  @Test
  void theGaugeIsRegisteredAtZero_andCountsOnlyTheContradictingOverrides() {
    ShipTypeRepository repository = mock(ShipTypeRepository.class);
    when(repository.findWithForcedConceptOverride())
        .thenReturn(
            List.of(
                shipType(ConceptOverride.CONCEPT_SHIP),
                shipType(ConceptOverride.CONCEPT_SHIP),
                shipType(ConceptOverride.FLIGHT_READY)))
        .thenReturn(List.of(shipType(ConceptOverride.FLIGHT_READY)));
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    ConceptOverrideBusinessGauges gauges = new ConceptOverrideBusinessGauges(repository);

    gauges.register(registry);
    Gauge gauge =
        registry.get(CatalogueMetricNames.CATALOGUE_CONCEPT_OVERRIDES_CONTRADICTED).gauge();
    assertThat(gauge.getId().getTags()).isEmpty();
    assertThat(gauge.value()).isZero();

    gauges.sample();
    assertThat(gauge.value()).isEqualTo(2.0);

    gauges.sample();
    assertThat(gauge.value()).isZero();
  }

  /**
   * Builds a ship type the game files list, with an override.
   *
   * @param override the concept-ship override it gets
   * @return the unsaved ship type with a P4K GUID
   */
  private static ShipType shipType(ConceptOverride override) {
    ShipType shipType = new ShipType();
    shipType.setName("Gauge ship " + UUID.randomUUID());
    shipType.setP4kUuid(UUID.randomUUID());
    return ConceptOverrideFixtures.withOverride(shipType, override);
  }
}
