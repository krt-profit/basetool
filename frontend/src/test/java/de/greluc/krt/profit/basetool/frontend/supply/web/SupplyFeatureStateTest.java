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

package de.greluc.krt.profit.basetool.frontend.supply.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.supply.client.SupplyBackendClient;
import de.greluc.krt.profit.basetool.frontend.supply.model.SupplyStateDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for {@link SupplyFeatureState}: which answer counts and which is asked again. */
@ExtendWith(MockitoExtension.class)
class SupplyFeatureStateTest {

  @Mock private SupplyBackendClient supplyClient;

  @InjectMocks private SupplyFeatureState featureState;

  @Test
  void aStoredAnswerIsReadOnce() {
    when(supplyClient.state()).thenReturn(new SupplyStateDto(false));

    assertThat(featureState.enabled()).isFalse();
    assertThat(featureState.enabled()).isFalse();

    verify(supplyClient, times(1)).state();
  }

  @Test
  void anEmptyStateBodyAnswersOffAndIsAskedAgain() {
    when(supplyClient.state()).thenReturn(null, new SupplyStateDto(true));

    assertThat(featureState.enabled()).isFalse();
    assertThat(featureState.enabled()).isTrue();
  }

  @Test
  void evictingAsksAgain() {
    when(supplyClient.state()).thenReturn(new SupplyStateDto(true), new SupplyStateDto(false));

    assertThat(featureState.enabled()).isTrue();
    featureState.evict();
    assertThat(featureState.enabled()).isFalse();
  }
}
