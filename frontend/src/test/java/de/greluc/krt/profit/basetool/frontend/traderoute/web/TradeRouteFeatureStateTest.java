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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import org.junit.jupiter.api.Test;

/** The remembered state of the route tool (REQ-TRADE-168). */
class TradeRouteFeatureStateTest {

  private final TradeRouteBackendClient backend = mock(TradeRouteBackendClient.class);
  private final TradeRouteFeatureState state = new TradeRouteFeatureState(backend);

  @Test
  void oneAnswerServesSeveralPagesUntilAnAdminChangesTheSwitch() {
    when(backend.state()).thenReturn(new TradeRouteStateResponse(true, 50, 100));

    assertThat(state.enabled()).isTrue();
    assertThat(state.savedRouteLimit()).isEqualTo(50);
    assertThat(state.flightHistoryLimit()).isEqualTo(100);
    verify(backend, times(1)).state();

    when(backend.state()).thenReturn(new TradeRouteStateResponse(false, 50, 100));
    assertThat(state.enabled()).isTrue();
    state.evict();
    assertThat(state.enabled()).isFalse();
  }

  @Test
  void aFailedReadHidesTheToolElsewhereReadsAsAnOutageOnItsPagesAndIsNotRemembered() {
    when(backend.state())
        .thenThrow(new BackendServiceException("down", null, 503))
        .thenThrow(new BackendServiceException("down", null, 503))
        .thenReturn(null)
        .thenReturn(new TradeRouteStateResponse(true, 50, 100));

    assertThat(state.enabled()).isFalse();
    assertThatExceptionOfType(BackendServiceException.class).isThrownBy(state::isOn);
    assertThatExceptionOfType(BackendServiceException.class).isThrownBy(state::isOn);
    assertThat(state.isOn()).isTrue();
  }
}
