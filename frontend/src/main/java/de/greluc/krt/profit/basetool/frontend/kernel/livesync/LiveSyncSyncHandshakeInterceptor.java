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

import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.security.SessionGateHandoff;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ActiveSquadronContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Prepares a multiplexed {@code /ws/sync} live-sync handshake (REQ-FE-015, ADR-0094).
 *
 * <p>Marks the future session {@linkplain LiveSyncWebSocketHandler#ATTR_MULTIPLEXED multiplexed}
 * and captures, on the servlet thread, what the authorization of its subscribes and of the rooms it
 * then holds needs: the active-org-unit pin ({@link ActiveSquadronContext}), the id of the HTTP
 * session the socket belongs to, and — only together with a live access token that carries an
 * expiry — the token, its expiry, the caller's authorities and own id. The token is obtained
 * through the single-flight authorized-client manager, so an expired one is refreshed before it is
 * captured (REQ-SEC-012). It also relays a session gate's mark via {@link #relaySessionGate}.
 *
 * <p>A missing, expired or expiry-less token never blocks the handshake, but then nothing that
 * admits a checked room is captured: such a socket joins authentication-only rooms alone. A socket
 * that holds a checked room is therefore always bound to a token expiry, after which the handler
 * closes it so the reconnect's handshake reads the session's current authorities.
 */
@Slf4j
@RequiredArgsConstructor
public class LiveSyncSyncHandshakeInterceptor implements HandshakeInterceptor {

  /** OAuth2 client registration id whose token authorizes the backend reads. */
  private static final String REGISTRATION_ID = "keycloak";

  /** Single-flight manager that loads the session's client and refreshes an expired token. */
  private final OAuth2AuthorizedClientManager authorizedClientManager;

  /**
   * Marks the future session multiplexed and captures the pin, the HTTP session id and, with a live
   * expiring token, the token, its expiry, the authorities and the caller's id; always proceeds.
   *
   * @param request the handshake (HTTP upgrade) request
   * @param response the handshake response
   * @param wsHandler the target handler (unused)
   * @param attributes the future WebSocket-session attributes that receive the captured values
   * @return always {@code true}; authentication is enforced upstream
   */
  @Override
  public boolean beforeHandshake(
      @NotNull ServerHttpRequest request,
      @NotNull ServerHttpResponse response,
      @NotNull WebSocketHandler wsHandler,
      @NotNull Map<String, Object> attributes) {
    attributes.put(LiveSyncWebSocketHandler.ATTR_MULTIPLEXED, Boolean.TRUE);
    relaySessionGate(request, attributes);
    UUID activeOrgUnit = ActiveSquadronContext.get();
    if (activeOrgUnit != null) {
      attributes.put(LiveSyncWebSocketHandler.ATTR_ACTIVE_ORG_UNIT, activeOrgUnit);
    }
    if (!(request instanceof ServletServerHttpRequest servletRequest)
        || !(response instanceof ServletServerHttpResponse servletResponse)) {
      return true;
    }
    HttpSession httpSession = servletRequest.getServletRequest().getSession(false);
    if (httpSession != null) {
      attributes.put(LiveSyncWebSocketHandler.ATTR_HTTP_SESSION_ID, httpSession.getId());
    }
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null) {
      return true;
    }
    try {
      OAuth2AccessToken token =
          liveExpiringToken(
              authorizedClientManager.authorize(
                  OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION_ID)
                      .principal(authentication)
                      .attribute(
                          HttpServletRequest.class.getName(), servletRequest.getServletRequest())
                      .attribute(
                          HttpServletResponse.class.getName(), servletResponse.getServletResponse())
                      .build()));
      if (token != null) {
        attributes.put(LiveSyncWebSocketHandler.ATTR_ACCESS_TOKEN, token.getTokenValue());
        attributes.put(LiveSyncWebSocketHandler.ATTR_TOKEN_EXPIRES_AT, token.getExpiresAt());
        captureIdentity(authentication, attributes);
      }
    } catch (RuntimeException e) {
      log.debug(
          "Live-sync /ws/sync handshake could not obtain an access token; the socket joins"
              + " authentication-only rooms alone",
          e);
    }
    return true;
  }

  /**
   * Returns the client's access token when it carries an expiry that has not passed yet.
   *
   * @param client the authorized client the manager returned; may be {@code null}
   * @return the token, or {@code null} when there is none, it has no expiry or it has expired
   */
  @Nullable
  private static OAuth2AccessToken liveExpiringToken(@Nullable OAuth2AuthorizedClient client) {
    OAuth2AccessToken token = client == null ? null : client.getAccessToken();
    Instant expiresAt = token == null ? null : token.getExpiresAt();
    return expiresAt != null && expiresAt.isAfter(Instant.now()) ? token : null;
  }

  /**
   * Captures the caller's authorities and own id, which admit the role-gated and personal rooms.
   *
   * @param authentication the handshake's authentication
   * @param attributes the future WebSocket-session attributes
   */
  private static void captureIdentity(
      @NotNull Authentication authentication, @NotNull Map<String, Object> attributes) {
    Set<String> authorities =
        authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toUnmodifiableSet());
    attributes.put(LiveSyncWebSocketHandler.ATTR_AUTHORITIES, authorities);
    if (authentication.getPrincipal() instanceof OidcUser principal) {
      UUID subject = CurrentUser.userId(principal);
      if (subject != null) {
        attributes.put(LiveSyncWebSocketHandler.ATTR_SUBJECT, subject);
      }
    }
  }

  /**
   * Copies a session gate's mark (the consent's or the home location's) from the handshake request
   * onto the future session, so {@link LiveSyncWebSocketHandler#afterConnectionEstablished} can
   * close the socket with a terminal code (REQ-SEC-028, REQ-PATCH-020).
   *
   * @param request the handshake request, carrying the gate's mark as a request attribute
   * @param attributes the future WebSocket-session attributes
   */
  private static void relaySessionGate(
      @NotNull ServerHttpRequest request, @NotNull Map<String, Object> attributes) {
    if (!(request instanceof ServletServerHttpRequest servletRequest)) {
      return;
    }
    String gateUrl = SessionGateHandoff.gateUrl(servletRequest.getServletRequest());
    if (gateUrl != null) {
      attributes.put(LiveSyncWebSocketHandler.ATTR_SESSION_GATE, gateUrl);
    }
  }

  /**
   * No-op: all preparation happens in {@link #beforeHandshake}.
   *
   * @param request the handshake request (unused)
   * @param response the handshake response (unused)
   * @param wsHandler the target handler (unused)
   * @param exception any handshake failure (unused)
   */
  @Override
  public void afterHandshake(
      @NotNull ServerHttpRequest request,
      @NotNull ServerHttpResponse response,
      @NotNull WebSocketHandler wsHandler,
      Exception exception) {}
}
