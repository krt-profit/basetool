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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.frontend.kernel.observability.RequestLoggingFilter;
import de.greluc.krt.profit.basetool.frontend.kernel.session.SessionDebugFilter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(classes = SecurityConfig.class)
class RoleHierarchyTest {

  @MockitoBean private RequestLoggingFilter requestLoggingFilter;

  @MockitoBean private BackendRoleSyncFilter backendRoleSyncFilter;

  @MockitoBean private SessionGateFilter sessionGateFilter;

  @MockitoBean private BotProtectionFilter botProtectionFilter;

  @MockitoBean private SessionDebugFilter sessionDebugFilter;

  @MockitoBean private SsoReAuthenticationEntryPoint ssoReAuthenticationEntryPoint;

  @MockitoBean private CspNonceFilter cspNonceFilter;

  @MockitoBean private MeterRegistry meterRegistry;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @MockitoBean
  private OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest>
      oauthAuthorizationCodeTokenResponseClient;

  @Autowired private RoleHierarchy roleHierarchy;

  @Test
  void retiredOfficerAuthorityReachesNothingElse() {
    Collection<? extends GrantedAuthority> reachable =
        roleHierarchy.getReachableGrantedAuthorities(
            List.of(new SimpleGrantedAuthority("ROLE_OFFICER")));

    assertTrue(
        reachable.stream().noneMatch(a -> a.getAuthority().equals("ROLE_LOGISTICIAN")),
        "ROLE_OFFICER must carry no hierarchy edge. Reachable: " + reachable);
  }

  /** The catalogue curator carries no hierarchy edge: it reaches only itself (REQ-SEC-095). */
  @Test
  void catalogueCuratorReachesOnlyItself() {
    Collection<? extends GrantedAuthority> reachable =
        roleHierarchy.getReachableGrantedAuthorities(
            List.of(new SimpleGrantedAuthority(Roles.authority(Roles.CATALOGUE_CURATOR))));
    assertEquals(
        List.of(Roles.authority(Roles.CATALOGUE_CURATOR)),
        reachable.stream().map(GrantedAuthority::getAuthority).toList(),
        "ROLE_CATALOGUE_CURATOR must carry no hierarchy edge. Reachable: " + reachable);
  }

  @Test
  void adminShouldReachLogistician() {
    Collection<? extends GrantedAuthority> reachable =
        roleHierarchy.getReachableGrantedAuthorities(
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

    assertTrue(
        reachable.stream().anyMatch(a -> a.getAuthority().equals("ROLE_LOGISTICIAN")),
        "ROLE_ADMIN should reach ROLE_LOGISTICIAN. Reachable: " + reachable);
  }
}
