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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.ui.ExtendedModelMap;

/**
 * Unit tests for {@link TradeRouteNavigationAdvice}: when the navigation shows the route tool and
 * whose flight the bar follows (REQ-TRADE-161, REQ-TRADE-168).
 */
@ExtendWith(MockitoExtension.class)
class TradeRouteNavigationAdviceTest {

  private static final String MEMBER = "00000000-0000-0000-0000-000000000001";

  @Mock private TradeRouteFeatureState featureState;
  @Mock private FrontendAuthHelperService authHelper;

  private final ExtendedModelMap model = new ExtendedModelMap();
  private TradeRouteNavigationAdvice advice;

  @BeforeEach
  void setUp() {
    advice = new TradeRouteNavigationAdvice(featureState, authHelper);
  }

  @Test
  void aMemberHearsTheirOwnRoomWhileTheToolIsOn() {
    signIn(true, true);

    expose(member());

    assertThat(model).containsEntry("tradeRoutesEnabled", true);
    assertThat(String.valueOf(model.get("flightTopic"))).endsWith(MEMBER);
  }

  @Test
  void anAccountWithoutTheMemberRoleGetsNoBar() {
    signIn(true, false);

    expose(member());

    assertThat(model).containsEntry("tradeRoutesEnabled", true).containsEntry("flightTopic", null);
  }

  @Test
  void aSwitchedOffToolShowsNeitherPagesNorBar() {
    when(authHelper.isAuthenticated()).thenReturn(true);
    when(featureState.enabled()).thenReturn(false);

    expose(mock(OidcUser.class));

    assertThat(model).containsEntry("tradeRoutesEnabled", false).containsEntry("flightTopic", null);
  }

  @Test
  void anAnonymousCallerNeverReadsTheSwitch() {
    when(authHelper.isAuthenticated()).thenReturn(false);

    expose(null);

    assertThat(model).containsEntry("tradeRoutesEnabled", false).containsEntry("flightTopic", null);
    verifyNoInteractions(featureState);
  }

  private void signIn(boolean enabled, boolean memberOrAbove) {
    when(authHelper.isAuthenticated()).thenReturn(true);
    when(authHelper.isMemberOrAbove()).thenReturn(memberOrAbove);
    when(featureState.enabled()).thenReturn(enabled);
  }

  private OidcUser member() {
    OidcUser user = mock(OidcUser.class);
    when(user.getSubject()).thenReturn(MEMBER);
    return user;
  }

  private void expose(OidcUser principal) {
    advice.exposeTradeRoutes(new MockHttpServletRequest(), principal, model);
  }
}
