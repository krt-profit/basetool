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

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.security.SessionGateHandoff;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ActiveSquadronContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.socket.WebSocketHandler;

/**
 * Tests for {@link LiveSyncSyncHandshakeInterceptor}: it always marks the future session
 * multiplexed and proceeds, records the HTTP session and the active-org-unit pin, relays the
 * consent gate's handoff mark, captures the token, its expiry, the authorities and the member's id
 * only together with a live expiring token, and still proceeds without any of them when the manager
 * returns nothing, throws or hands back an expired or expiry-less token.
 */
class LiveSyncSyncHandshakeInterceptorTest {

  private OAuth2AuthorizedClientManager authorizedClientManager;
  private LiveSyncSyncHandshakeInterceptor interceptor;
  private ServerHttpRequest request;
  private ServerHttpResponse response;
  private WebSocketHandler wsHandler;
  private Map<String, Object> attributes;

  @BeforeEach
  void setUp() {
    authorizedClientManager = mock(OAuth2AuthorizedClientManager.class);
    interceptor = new LiveSyncSyncHandshakeInterceptor(authorizedClientManager);
    request = new ServletServerHttpRequest(new MockHttpServletRequest());
    response = new ServletServerHttpResponse(new MockHttpServletResponse());
    wsHandler = mock(WebSocketHandler.class);
    attributes = new HashMap<>();
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken("user", "n/a"));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    ActiveSquadronContext.clear();
  }

  @Test
  void alwaysMarksMultiplexedAndProceeds() {
    boolean proceed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(proceed).isTrue();
    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_MULTIPLEXED)).isEqualTo(Boolean.TRUE);
  }

  @Test
  void capturesAccessTokenSnapshot() {
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "tok-123",
                Instant.now(),
                Instant.now().plusSeconds(300)));
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_ACCESS_TOKEN)).isEqualTo("tok-123");
  }

  @Test
  void recordsTheTokenExpiryForTheHandlersLapseCheck() {
    Instant expiresAt = Instant.now().plusSeconds(300);
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "tok-123",
                Instant.now().minusSeconds(1),
                expiresAt));
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_TOKEN_EXPIRES_AT)).isEqualTo(expiresAt);
  }

  @Test
  void doesNotCaptureAnAlreadyExpiredToken() {
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "stale",
                Instant.now().minusSeconds(600),
                Instant.now().minusSeconds(300)));
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes).doesNotContainKey(LiveSyncWebSocketHandler.ATTR_ACCESS_TOKEN);
    assertThat(attributes).doesNotContainKey(LiveSyncWebSocketHandler.ATTR_TOKEN_EXPIRES_AT);
  }

  /**
   * The token comes from the authorized-client manager, handed the handshake's servlet request and
   * response, so an expired token is refreshed single-flight before it is captured.
   */
  @Test
  void obtainsTheTokenThroughTheManagerWithTheHandshakeRequestAndResponse() {
    MockHttpServletRequest servletRequest = new MockHttpServletRequest();
    MockHttpServletResponse servletResponse = new MockHttpServletResponse();
    OAuth2AuthorizedClient refreshed = mock(OAuth2AuthorizedClient.class);
    when(refreshed.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "refreshed-tok",
                Instant.now(),
                Instant.now().plusSeconds(300)));
    when(authorizedClientManager.authorize(any())).thenReturn(refreshed);

    interceptor.beforeHandshake(
        new ServletServerHttpRequest(servletRequest),
        new ServletServerHttpResponse(servletResponse),
        wsHandler,
        attributes);

    ArgumentCaptor<OAuth2AuthorizeRequest> captor =
        ArgumentCaptor.forClass(OAuth2AuthorizeRequest.class);
    verify(authorizedClientManager).authorize(captor.capture());
    OAuth2AuthorizeRequest sent = captor.getValue();
    assertThat(sent.getClientRegistrationId()).isEqualTo("keycloak");
    assertThat(sent.getPrincipal().getName()).isEqualTo("user");
    assertThat((Object) sent.getAttribute(HttpServletRequest.class.getName()))
        .isSameAs(servletRequest);
    assertThat((Object) sent.getAttribute(HttpServletResponse.class.getName()))
        .isSameAs(servletResponse);
    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_ACCESS_TOKEN))
        .isEqualTo("refreshed-tok");
  }

  @Test
  void capturesAuthoritiesVerbatim() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "user",
                "n/a",
                List.of(
                    new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"),
                    new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))));
    OAuth2AuthorizedClient client = liveClient();
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    Object captured = attributes.get(LiveSyncWebSocketHandler.ATTR_AUTHORITIES);
    assertThat(captured).isInstanceOf(Set.class);
    assertThat((Set<?>) captured)
        .extracting(Object::toString)
        .containsExactlyInAnyOrder("ROLE_BANK_EMPLOYEE", "ROLE_KRT_MEMBER");
  }

  @Test
  void capturesTheMembersOwnIdForThePersonalRooms() {
    UUID member = UUID.randomUUID();
    OidcUser principal =
        new DefaultOidcUser(
            List.of(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")),
            OidcIdToken.withTokenValue("id-token")
                .subject(member.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, "n/a", principal.getAuthorities()));
    OAuth2AuthorizedClient client = liveClient();
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_SUBJECT)).isEqualTo(member);
  }

  /**
   * A token without an expiry is not captured, and neither is anything that admits a checked room:
   * such a socket could otherwise hold a role-gated room with no deadline (REQ-FE-015).
   */
  @Test
  void aTokenWithoutExpiry_capturesNothingThatAdmitsACheckedRoom() {
    authenticateAsAdminMember();
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "no-exp", null, null));
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    boolean proceed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(proceed).isTrue();
    assertNothingThatAdmitsACheckedRoom();
  }

  /** An expired token leaves the authorities and the member's id uncaptured too. */
  @Test
  void anExpiredToken_capturesNeitherTheAuthoritiesNorTheMembersId() {
    authenticateAsAdminMember();
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "stale",
                Instant.now().minusSeconds(600),
                Instant.now().minusSeconds(300)));
    when(authorizedClientManager.authorize(any())).thenReturn(client);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertNothingThatAdmitsACheckedRoom();
  }

  /** The id of the HTTP session is recorded, so the session's end closes the socket. */
  @Test
  void recordsTheHttpSessionTheSocketBelongsTo() {
    MockHttpServletRequest servletRequest = new MockHttpServletRequest();
    servletRequest.setSession(new MockHttpSession(null, "http-session-1"));

    interceptor.beforeHandshake(
        new ServletServerHttpRequest(servletRequest), response, wsHandler, attributes);

    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_HTTP_SESSION_ID))
        .isEqualTo("http-session-1");
  }

  @Test
  void capturesActiveOrgUnitPin() {
    UUID pin = UUID.randomUUID();
    ActiveSquadronContext.set(pin);

    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_ACTIVE_ORG_UNIT)).isEqualTo(pin);
  }

  /**
   * The consent gate's mark is relayed onto the session — and the handshake still proceeds.
   *
   * <p>Proceeding is the point: refusing here would produce the same bare {@code 1006} the mark
   * exists to avoid, and only a socket that actually opens can be closed with a code the client can
   * read as terminal (REQ-SEC-028).
   */
  @Test
  void relaysTheConsentGateMarkAndStillProceeds() {
    MockHttpServletRequest servletRequest = new MockHttpServletRequest();
    SessionGateHandoff.mark(servletRequest, "/terms/accept");

    boolean proceed =
        interceptor.beforeHandshake(
            new ServletServerHttpRequest(servletRequest), response, wsHandler, attributes);

    assertThat(proceed).isTrue();
    assertThat(attributes.get(LiveSyncWebSocketHandler.ATTR_SESSION_GATE))
        .isEqualTo("/terms/accept");
  }

  /** An unmarked handshake — the overwhelmingly common case — carries no gate attribute. */
  @Test
  void unmarkedHandshakeCarriesNoConsentGateAttribute() {
    interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(attributes).doesNotContainKey(LiveSyncWebSocketHandler.ATTR_SESSION_GATE);
  }

  @Test
  void noAuthorizedClient_proceedsWithoutToken() {
    authenticateAsAdminMember();
    when(authorizedClientManager.authorize(any())).thenReturn(null);

    boolean proceed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(proceed).isTrue();
    assertNothingThatAdmitsACheckedRoom();
  }

  @Test
  void refreshFailure_proceedsWithoutToken() {
    authenticateAsAdminMember();
    when(authorizedClientManager.authorize(any())).thenThrow(new IllegalStateException("boom"));

    boolean proceed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

    assertThat(proceed).isTrue();
    assertNothingThatAdmitsACheckedRoom();
  }

  /**
   * An authorized client whose token carries a five-minute expiry.
   *
   * @return the mocked client
   */
  private static OAuth2AuthorizedClient liveClient() {
    OAuth2AuthorizedClient client = mock(OAuth2AuthorizedClient.class);
    when(client.getAccessToken())
        .thenReturn(
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "live-tok",
                Instant.now(),
                Instant.now().plusSeconds(300)));
    return client;
  }

  /** Signs in an OIDC member holding Admin, whose authorities and id would admit checked rooms. */
  private static void authenticateAsAdminMember() {
    OidcUser principal =
        new DefaultOidcUser(
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")),
            OidcIdToken.withTokenValue("id-token")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, "n/a", principal.getAuthorities()));
  }

  /** Asserts that neither the token, its expiry, the authorities nor the member's id was stored. */
  private void assertNothingThatAdmitsACheckedRoom() {
    assertThat(attributes)
        .doesNotContainKeys(
            LiveSyncWebSocketHandler.ATTR_ACCESS_TOKEN,
            LiveSyncWebSocketHandler.ATTR_TOKEN_EXPIRES_AT,
            LiveSyncWebSocketHandler.ATTR_AUTHORITIES,
            LiveSyncWebSocketHandler.ATTR_SUBJECT);
  }
}
