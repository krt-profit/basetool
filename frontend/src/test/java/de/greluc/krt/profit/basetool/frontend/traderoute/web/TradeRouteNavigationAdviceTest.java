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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

/** Unit tests of {@link TradeRouteNavigationAdvice}: who asks for the switch and what it shows. */
@ExtendWith(MockitoExtension.class)
class TradeRouteNavigationAdviceTest {

  @Mock private TradeRouteFeatureState featureState;
  @Mock private FrontendAuthHelperService authHelper;

  private TradeRouteNavigationAdvice advice;

  @BeforeEach
  void setUp() {
    advice = new TradeRouteNavigationAdvice(featureState, authHelper);
  }

  @Test
  void aMemberSeesThePagesWhileTheToolIsOn() {
    when(authHelper.isMemberOrAbove()).thenReturn(true);
    when(featureState.enabled()).thenReturn(true, false);

    assertThat(advice.tradeRoutesEnabled(new MockHttpServletRequest())).isTrue();
    assertThat(advice.tradeRoutesEnabled(new MockHttpServletRequest())).isFalse();
  }

  @Test
  void anAccountWithoutTheMemberRoleNeverAsksForTheSwitch() {
    when(authHelper.isMemberOrAbove()).thenReturn(false);

    assertThat(advice.tradeRoutesEnabled(new MockHttpServletRequest())).isFalse();

    verifyNoInteractions(featureState);
  }
}
