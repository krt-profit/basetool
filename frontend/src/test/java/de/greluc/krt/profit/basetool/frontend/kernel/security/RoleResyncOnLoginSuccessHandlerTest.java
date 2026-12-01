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

package de.greluc.krt.profit.basetool.frontend.kernel.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * Unit tests for {@link RoleResyncOnLoginSuccessHandler}: a login inside an existing session drops
 * the role-sync stamp, so the step-up sign-in gets its backend roles on the next request
 * (REQ-SEC-082), and the navigation is delegated unchanged.
 */
@ExtendWith(MockitoExtension.class)
class RoleResyncOnLoginSuccessHandlerTest {

  @Mock private AuthenticationSuccessHandler delegate;

  private final Authentication authentication = new TestingAuthenticationToken("member", "n/a");

  @Test
  void aLoginInsideASyncedSessionMakesTheNextRequestResync() throws Exception {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(BackendRoleSyncFilter.ROLES_SYNCED_AT_FLAG, System.currentTimeMillis());
    session.setAttribute(
        BackendRoleSyncFilter.APPROVAL_STATE_FLAG, BackendRoleSyncFilter.STATE_ACTIVE);
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);
    MockHttpServletResponse response = new MockHttpServletResponse();

    new RoleResyncOnLoginSuccessHandler(delegate)
        .onAuthenticationSuccess(request, response, authentication);

    assertThat(session.getAttribute(BackendRoleSyncFilter.ROLES_SYNCED_AT_FLAG)).isNull();
    assertThat(session.getAttribute(BackendRoleSyncFilter.APPROVAL_STATE_FLAG))
        .as("the terminal approval verdict stays cached")
        .isEqualTo(BackendRoleSyncFilter.STATE_ACTIVE);
    verify(delegate).onAuthenticationSuccess(request, response, authentication);
  }

  @Test
  void aLoginWithoutASessionCreatesNoneAndStillNavigates() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    new RoleResyncOnLoginSuccessHandler(delegate)
        .onAuthenticationSuccess(request, response, authentication);

    assertThat(request.getSession(false)).isNull();
    verify(delegate).onAuthenticationSuccess(request, response, authentication);
  }
}
