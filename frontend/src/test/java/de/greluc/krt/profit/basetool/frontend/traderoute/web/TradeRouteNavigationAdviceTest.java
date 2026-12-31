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
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.ui.ExtendedModelMap;

/**
 * Unit tests of {@link TradeRouteNavigationAdvice}: who asks for the switch, when the navigation
 * shows the route tool and whose flight the bar follows (REQ-TRADE-161, REQ-TRADE-168).
 */
@ExtendWith(MockitoExtension.class)
class TradeRouteNavigationAdviceTest {

  private static final String MEMBER = new UUID(0, 1).toString();

  @Mock private TradeRouteFeatureState featureState;

  private final ExtendedModelMap model = new ExtendedModelMap();
  private TradeRouteNavigationAdvice advice;

  @BeforeEach
  void setUp() {
    advice = new TradeRouteNavigationAdvice(featureState, new FrontendAuthHelperService());
  }

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ROLE_KRT_MEMBER", "ROLE_ADMIN"})
  void aMemberSeesThePagesAndHearsTheirOwnRoomWhileTheToolIsOn(String authority) {
    signIn(authority);
    when(featureState.enabled()).thenReturn(true);

    expose(member());

    assertThat(model)
        .containsEntry("tradeRoutesMember", true)
        .containsEntry("tradeRoutesEnabled", true);
    assertThat(String.valueOf(model.get("flightTopic"))).endsWith(MEMBER);
  }

  @Test
  void aSwitchedOffToolShowsNeitherPagesNorBar() {
    signIn("ROLE_KRT_MEMBER");
    when(featureState.enabled()).thenReturn(false);

    expose(mock(OidcUser.class));

    assertThat(model).containsEntry("tradeRoutesMember", true);
    assertNothingShown();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ROLE_LOGISTICIAN", "ROLE_MISSION_MANAGER", "ROLE_BANK_EMPLOYEE"})
  void anAccountTheBackendRefusesNeverAsksForTheSwitch(String authority) {
    signIn(authority);

    expose(mock(OidcUser.class));

    assertThat(model).containsEntry("tradeRoutesMember", false);
    assertNothingShown();
    verifyNoInteractions(featureState);
  }

  @Test
  void anAnonymousCallerNeverAsksForTheSwitch() {
    expose(null);

    assertNothingShown();
    verifyNoInteractions(featureState);
  }

  private void assertNothingShown() {
    assertThat(model).containsEntry("tradeRoutesEnabled", false).containsEntry("flightTopic", null);
  }

  private static void signIn(String authority) {
    SecurityContextHolder.getContext()
        .setAuthentication(new TestingAuthenticationToken("user", "pw", authority));
  }

  private static OidcUser member() {
    OidcUser user = mock(OidcUser.class);
    when(user.getSubject()).thenReturn(MEMBER);
    return user;
  }

  private void expose(OidcUser principal) {
    advice.exposeTradeRoutes(new MockHttpServletRequest(), principal, model);
  }
}
