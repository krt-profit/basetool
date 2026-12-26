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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/** When the navigation hears that the route tool is on. */
class TradeRouteNavigationAdviceTest {

  private final TradeRouteFeatureState featureState = mock(TradeRouteFeatureState.class);
  private final FrontendAuthHelperService authHelper = mock(FrontendAuthHelperService.class);
  private final TradeRouteNavigationAdvice advice =
      new TradeRouteNavigationAdvice(featureState, authHelper);

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aSignedInCallerSeesTheSwitch(boolean on) {
    when(authHelper.isAuthenticated()).thenReturn(true);
    when(featureState.enabled()).thenReturn(on);

    assertThat(advice.tradeRoutesEnabled(new MockHttpServletRequest())).isEqualTo(on);
  }

  @Test
  void anAnonymousCallerNeverSeesTheToolAndTheSwitchIsNotRead() {
    when(authHelper.isAuthenticated()).thenReturn(false);

    assertThat(advice.tradeRoutesEnabled(new MockHttpServletRequest())).isFalse();
    verifyNoInteractions(featureState);
  }
}
