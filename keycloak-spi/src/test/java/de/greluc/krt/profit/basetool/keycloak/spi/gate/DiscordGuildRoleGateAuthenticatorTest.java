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

package de.greluc.krt.profit.basetool.keycloak.spi.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.keycloak.spi.LogCapture;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.logging.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.AuthenticationFlowError;
import org.keycloak.authentication.authenticators.broker.AbstractIdpAuthenticator;
import org.keycloak.cookie.CookieProvider;
import org.keycloak.cookie.CookieType;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.forms.login.MessageType;
import org.keycloak.forms.login.freemarker.DetachedInfoStateChecker;
import org.keycloak.forms.login.freemarker.DetachedInfoStateCookie;
import org.keycloak.models.AuthenticatorConfigModel;
import org.keycloak.models.ClientModel;
import org.keycloak.models.Constants;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.TokenManager;
import org.keycloak.services.resources.LoginActionsService;
import org.keycloak.sessions.AuthenticationSessionModel;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Tests {@link DiscordGuildRoleGateAuthenticator#authenticate}: the fail-closed membership branches
 * and the fail-open account-existence precheck (REQ-SEC-022), including its skip paths.
 */
@ExtendWith(MockitoExtension.class)
class DiscordGuildRoleGateAuthenticatorTest {

  @Mock private AuthenticationFlowContext context;
  @Mock private DiscordMembershipChecker checker;
  @Mock private BackendAccountChecker backendChecker;
  @Mock private LoginFormsProvider form;
  @Mock private HttpClient discord;
  @Mock private HttpResponse<String> member;
  @Mock private AuthenticationSessionModel authSession;
  @Mock private RealmModel realm;
  @Mock private CookieProvider cookies;
  private final KeycloakSession session = mock(KeycloakSession.class, RETURNS_DEEP_STUBS);

  private static final Map<String, String> VALID_CONFIG =
      Map.of("guildId", "123", "krtMitgliedRoleId", "999");
  private static final String PRECHECK_URL =
      "https://backend:11261/internal/discord/account-existence";
  private static final String SECRET = "s3cr3t";

  private String precheckUrl;
  private String sharedSecret;
  private boolean accountLinking;

  /**
   * Builds the authenticator with overridden brokered-identity + environment seams, bypassing the
   * live session and process environment.
   */
  private DiscordGuildRoleGateAuthenticator authenticator(
      String token, String username, String email) {
    return new DiscordGuildRoleGateAuthenticator(checker, backendChecker) {
      @Override
      Brokered brokered(AuthenticationFlowContext ctx) {
        return token == null ? null : new Brokered(token, username, email);
      }

      @Override
      boolean isAccountLinking(AuthenticationFlowContext ctx) {
        return accountLinking;
      }

      @Override
      String backendPrecheckUrl() {
        return precheckUrl;
      }

      @Override
      String backendSharedSecret() {
        return sharedSecret;
      }
    };
  }

  /**
   * An allowed membership lookup whose member object carries the given per-guild nickname.
   *
   * @param nick the {@code nick} field, or {@code null} for none
   * @return the lookup the checker answers with
   */
  private static DiscordMembershipChecker.MemberLookup allowed(String nick) {
    String body =
        nick == null
            ? "{\"nick\":null,\"roles\":[\"999\"]}"
            : "{\"nick\":\"" + nick + "\",\"roles\":[\"999\"]}";
    return new DiscordMembershipChecker.MemberLookup(DiscordMembershipChecker.Result.ALLOWED, body);
  }

  private void stubConfig(Map<String, String> config) {
    AuthenticatorConfigModel model = mock(AuthenticatorConfigModel.class);
    when(model.getConfig()).thenReturn(config);
    when(context.getAuthenticatorConfig()).thenReturn(model);
  }

  private void stubDenyForm() {
    when(context.form()).thenReturn(form);
    when(form.setError(anyString())).thenReturn(form);
    when(form.createErrorPage(any())).thenReturn(mock(Response.class));
  }

  private void stubAttachedDenial() {
    UriInfo uri = mock(UriInfo.class);
    when(uri.getBaseUri()).thenReturn(URI.create("https://sso.example.test/auth/"));
    when(uri.getQueryParameters()).thenReturn(new MultivaluedHashMap<>());
    when(context.getUriInfo()).thenReturn(uri);
    when(context.getSession()).thenReturn(session);
    when(context.getRealm()).thenReturn(realm);
    when(context.getAuthenticationSession()).thenReturn(authSession);
    when(realm.getName()).thenReturn("basetool");
    when(realm.getAccessCodeLifespanUserAction()).thenReturn(300);
    when(session.getContext().getHttpRequest().getUri()).thenReturn(uri);
    doReturn(cookies).when(session).getProvider(CookieProvider.class);
    when(session.tokens().encode(any(DetachedInfoStateCookie.class))).thenReturn("signed-cookie");
  }

  private void assertReloadableDenial(String messageKey, String expectedClientId) {
    ArgumentCaptor<Response> challenge = ArgumentCaptor.forClass(Response.class);
    verify(context).failure(eq(AuthenticationFlowError.ACCESS_DENIED), challenge.capture());
    verify(authSession).removeAuthNote(AbstractIdpAuthenticator.BROKERED_CONTEXT_NOTE);
    URI location = challenge.getValue().getLocation();
    assertEquals(Response.Status.SEE_OTHER.getStatusCode(), challenge.getValue().getStatus());

    ArgumentCaptor<DetachedInfoStateCookie> encoded =
        ArgumentCaptor.forClass(DetachedInfoStateCookie.class);
    verify(session.tokens()).encode(encoded.capture());
    DetachedInfoStateCookie cookie = encoded.getValue();
    String state = cookie.getRenderedUrlState();
    assertFalse(state.isBlank());
    assertEquals(
        URI.create(
            "https://sso.example.test/auth/realms/basetool/login-actions/detached-info?"
                + DetachedInfoStateChecker.STATE_CHECKER_PARAM
                + "="
                + state),
        location);
    verify(cookies).set(CookieType.AUTH_DETACHED, "signed-cookie", 300);
    assertEquals(expectedClientId, cookie.getClientUuid());
    assertNull(cookie.getMessageParameters());
    when(cookies.get(CookieType.AUTH_DETACHED)).thenReturn("signed-cookie");
    TokenManager tokens = session.tokens();
    doReturn(cookie).when(tokens).decode("signed-cookie", DetachedInfoStateCookie.class);
    when(session.getContext().getRealm()).thenReturn(realm);
    doReturn(form).when(session).getProvider(LoginFormsProvider.class);
    when(form.setDetachedAuthSession()).thenReturn(form);
    when(form.setMessage(MessageType.ERROR, messageKey, (Object[]) null)).thenReturn(form);
    when(form.createErrorPage(Response.Status.FORBIDDEN))
        .thenReturn(Response.status(Response.Status.FORBIDDEN).build());
    LoginActionsService login = new LoginActionsService(session, null);
    assertEquals(403, login.detachedInfo(state).getStatus());
    assertEquals(403, login.detachedInfo(state).getStatus());
  }

  @Test
  void deniesClosed_whenGuildOrRoleConfigMissing() {
    when(context.getAuthenticatorConfig()).thenReturn(null);
    stubDenyForm();

    try (LogCapture log = LogCapture.of(DiscordGuildRoleGateAuthenticator.class)) {
      authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

      assertTrue(log.logged(Level.SEVERE));
    }

    verify(context).failure(eq(AuthenticationFlowError.ACCESS_DENIED), any());
    verifyNoInteractions(checker, backendChecker);
  }

  /**
   * An API base URL other than {@code https://discord.com} fails closed before the user's token is
   * sent anywhere.
   */
  @Test
  void deniesClosed_whenApiBaseUrlIsNotTheDiscordApi() {
    stubConfig(
        Map.of(
            "guildId", "123", "krtMitgliedRoleId", "999", "apiBaseUrl", "http://127.0.0.1:9/api"));
    stubDenyForm();

    try (LogCapture log = LogCapture.of(DiscordGuildRoleGateAuthenticator.class)) {
      authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

      assertTrue(log.logged(Level.SEVERE));
    }

    verify(context).failure(eq(AuthenticationFlowError.ACCESS_DENIED), any());
    verifyNoInteractions(checker, backendChecker);
  }

  @Test
  void deniesClosed_whenBrokeredTokenMissing() {
    stubConfig(VALID_CONFIG);
    stubDenyForm();

    try (LogCapture log = LogCapture.of(DiscordGuildRoleGateAuthenticator.class)) {
      authenticator(null, null, null).authenticate(context);

      assertTrue(log.logged(Level.WARNING));
    }

    verify(context).failure(eq(AuthenticationFlowError.ACCESS_DENIED), any());
    verifyNoInteractions(checker, backendChecker);
  }

  @Test
  void denies_whenMembershipCheckerDenies() {
    stubConfig(VALID_CONFIG);
    stubAttachedDenial();
    ClientModel client = mock(ClientModel.class);
    when(authSession.getClient()).thenReturn(client);
    when(client.getId()).thenReturn("versekit-uuid");
    when(session.clients().getClientById(realm, "versekit-uuid")).thenReturn(client);
    ClientModel accountClient = mock(ClientModel.class);
    when(realm.getClientByClientId(Constants.ACCOUNT_MANAGEMENT_CLIENT_ID))
        .thenReturn(accountClient);
    when(accountClient.isEnabled()).thenReturn(true);
    when(checker.lookup(any(), any(), any(), any()))
        .thenReturn(
            DiscordMembershipChecker.MemberLookup.denied(
                DiscordMembershipChecker.Result.DENIED_NOT_MEMBER));

    try (LogCapture log = LogCapture.of(DiscordGuildRoleGateAuthenticator.class)) {
      authenticator("tok", "Maverick", "mav@example.com").authenticate(context);
      assertTrue(log.logged(Level.INFO));
      assertFalse(log.logged(Level.SEVERE));
    }

    assertReloadableDenial(DiscordGuildRoleGateAuthenticator.ERROR_MESSAGE_KEY, "versekit-uuid");
    verifyNoInteractions(backendChecker);
  }

  /** A denial without an authentication session still renders the error page. */
  @Test
  void denies_whenAuthenticationSessionAbsent() {
    stubConfig(VALID_CONFIG);
    stubDenyForm();
    when(checker.lookup(any(), any(), any(), any()))
        .thenReturn(
            DiscordMembershipChecker.MemberLookup.denied(
                DiscordMembershipChecker.Result.DENIED_NOT_MEMBER));

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).failure(eq(AuthenticationFlowError.ACCESS_DENIED), any());
    verify(form).setError(DiscordGuildRoleGateAuthenticator.ERROR_MESSAGE_KEY);
    verify(form).createErrorPage(Response.Status.FORBIDDEN);
    verifyNoInteractions(authSession);
  }

  @Test
  void succeeds_whenMembershipAllows_andPrecheckUnconfigured() {
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), eq("123"), eq("999"), eq("tok"))).thenReturn(allowed(null));

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
    verifyNoInteractions(backendChecker);
  }

  @Test
  void deniesAccountExists_whenBackendReportsExists() {
    precheckUrl = PRECHECK_URL;
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    stubAttachedDenial();
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed("Mav"));
    when(backendChecker.check(
            eq(PRECHECK_URL), eq(SECRET), eq("Maverick"), eq("mav@example.com"), eq("Mav")))
        .thenReturn(BackendAccountChecker.Result.EXISTS);

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    assertReloadableDenial(DiscordGuildRoleGateAuthenticator.ACCOUNT_EXISTS_MESSAGE_KEY, null);
  }

  @Test
  void succeeds_whenBackendReportsNotExists() {
    precheckUrl = PRECHECK_URL;
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed(null));
    when(backendChecker.check(any(), any(), any(), any(), any()))
        .thenReturn(BackendAccountChecker.Result.NOT_EXISTS);

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
  }

  @Test
  void succeedsFailOpen_whenBackendUnknown() {
    precheckUrl = PRECHECK_URL;
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed(null));
    when(backendChecker.check(any(), any(), any(), any(), any()))
        .thenReturn(BackendAccountChecker.Result.UNKNOWN);

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
  }

  @Test
  void skipsPrecheck_whenAccountLinking() {
    precheckUrl = PRECHECK_URL;
    sharedSecret = SECRET;
    accountLinking = true;
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed(null));

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
    verifyNoInteractions(backendChecker);
  }

  @Test
  void skipsPrecheck_whenUrlNotConfigured() {
    precheckUrl = null;
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed(null));

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
    verifyNoInteractions(backendChecker);
  }

  /**
   * A first login with the precheck configured makes exactly one Discord call, and the nickname
   * comes from that member object.
   */
  @Test
  void makesExactlyOneDiscordCallPerFirstLogin_andTakesTheNicknameFromIt() throws Exception {
    precheckUrl = PRECHECK_URL;
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    when(member.statusCode()).thenReturn(200);
    when(member.body()).thenReturn("{\"nick\":\"Mav\",\"roles\":[\"999\"]}");
    when(discord.send(
            any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
        .thenReturn(member);
    when(backendChecker.check(any(), any(), any(), any(), any()))
        .thenReturn(BackendAccountChecker.Result.NOT_EXISTS);
    DiscordMembershipChecker realChecker =
        new DiscordMembershipChecker(discord, Duration.ofSeconds(1), 2, Duration.ofMillis(10));
    DiscordGuildRoleGateAuthenticator gate =
        new DiscordGuildRoleGateAuthenticator(realChecker, backendChecker) {
          @Override
          Brokered brokered(AuthenticationFlowContext ctx) {
            return new Brokered("tok", "Maverick", "mav@example.com");
          }

          @Override
          boolean isAccountLinking(AuthenticationFlowContext ctx) {
            return false;
          }

          @Override
          String backendPrecheckUrl() {
            return precheckUrl;
          }

          @Override
          String backendSharedSecret() {
            return sharedSecret;
          }
        };

    gate.authenticate(context);

    verify(discord, times(1))
        .send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    verify(backendChecker)
        .check(eq(PRECHECK_URL), eq(SECRET), eq("Maverick"), eq("mav@example.com"), eq("Mav"));
    verify(context).success();
  }

  /** A denial carries no member body, so the fail-open precheck never runs on a denied login. */
  @Test
  void aDeniedLookupCarriesNoMemberBody() {
    DiscordMembershipChecker.MemberLookup denied =
        DiscordMembershipChecker.MemberLookup.denied(DiscordMembershipChecker.Result.DENIED_ERROR);

    org.junit.jupiter.api.Assertions.assertNull(denied.memberBody());
    org.junit.jupiter.api.Assertions.assertFalse(denied.toString().contains("roles"));
  }

  @Test
  void skipsPrecheck_whenUrlNotHttps() {
    precheckUrl = "http://backend:11261/internal/discord/account-existence";
    sharedSecret = SECRET;
    stubConfig(VALID_CONFIG);
    when(checker.lookup(any(), any(), any(), any())).thenReturn(allowed(null));

    authenticator("tok", "Maverick", "mav@example.com").authenticate(context);

    verify(context).success();
    verifyNoInteractions(backendChecker);
  }
}
