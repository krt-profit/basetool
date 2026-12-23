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

package de.greluc.krt.profit.basetool.keycloak.spi.exchange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.opentelemetry.api.trace.Span;
import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.common.Profile;
import org.keycloak.http.HttpRequest;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakUriInfo;
import org.keycloak.models.PasswordPolicy;
import org.keycloak.models.RealmModel;
import org.keycloak.models.ThemeManager;
import org.keycloak.protocol.ClientData;
import org.keycloak.protocol.LoginProtocol;
import org.keycloak.sessions.AuthenticationSessionModel;
import org.keycloak.sessions.RootAuthenticationSessionModel;
import org.keycloak.theme.Theme;
import org.keycloak.theme.beans.LocaleBean;
import org.keycloak.theme.freemarker.FreeMarkerProvider;
import org.keycloak.tracing.TracingProvider;

/** The language links of the page an outdated login link ends on (REQ-SEC-071). */
class ExpiredPageLanguageLinksTest {

  private static final String LAST_STEP =
      "https://kc.example/auth/realms/basetool/login-actions/authenticate"
          + "?execution=e1&client_id=basetool-frontend&tab_id=t1&client_data=cd";

  private final KeycloakSession session = mock(KeycloakSession.class);
  private final KeycloakUriInfo uri = mock(KeycloakUriInfo.class);
  private final RealmModel realm = mock(RealmModel.class);
  private final Map<String, Object> rendered = new HashMap<>();

  @BeforeAll
  static void enableKeycloaksDefaultFeatures() {
    Profile.defaults();
  }

  @BeforeEach
  void setUp() throws Exception {
    when(realm.getName()).thenReturn("basetool");
    when(realm.isInternationalizationEnabled()).thenReturn(true);
    when(realm.getSupportedLocalesStream()).thenAnswer(call -> Stream.of("de", "en"));
    when(realm.getPasswordPolicy()).thenReturn(PasswordPolicy.empty());

    ClientModel client = mock(ClientModel.class);
    when(client.getClientId()).thenReturn("basetool-frontend");
    HttpRequest request = mock(HttpRequest.class);
    when(request.getUri()).thenReturn(uri);
    when(uri.getBaseUri()).thenReturn(URI.create("https://kc.example/auth/"));

    KeycloakContext context = mock(KeycloakContext.class);
    when(context.getRealm()).thenReturn(realm);
    when(context.getClient()).thenReturn(client);
    when(context.getUri()).thenReturn(uri);
    when(context.getHttpRequest()).thenReturn(request);
    when(context.resolveLocale(any())).thenReturn(Locale.GERMAN);
    when(session.getContext()).thenReturn(context);

    Theme theme = mock(Theme.class);
    when(theme.getEnhancedMessages(any(), any())).thenReturn(new Properties());
    when(theme.getProperties()).thenReturn(new Properties());
    ThemeManager themes = mock(ThemeManager.class);
    when(themes.getTheme(Theme.Type.LOGIN)).thenReturn(theme);
    when(session.theme()).thenReturn(themes);

    TracingProvider tracing = mock(TracingProvider.class);
    when(tracing.getCurrentSpan()).thenReturn(Span.getInvalid());
    when(session.getProvider(TracingProvider.class)).thenReturn(tracing);
    FreeMarkerProvider freeMarker = mock(FreeMarkerProvider.class);
    when(freeMarker.processTemplate(anyMap(), anyString(), any()))
        .thenAnswer(call -> {
          rendered.putAll(call.getArgument(0));
          return "page";
        });
    when(session.getProvider(FreeMarkerProvider.class)).thenReturn(freeMarker);
  }

  @Test
  void onTheDiscordLoginPathTheyContinueTheLoginInsteadOfRepeatingAnIncompleteBrokerRequest()
      throws IOException {
    assertEquals(
        List.of(LAST_STEP + "&kc_locale=de", LAST_STEP + "&kc_locale=en"),
        languageLinksOfTheExpiredPageAt("/realms/basetool/broker/discord/login"));
  }

  @Test
  void onTheDiscordCallbackPathTheyContinueTheLoginToo() throws IOException {
    assertEquals(
        List.of(LAST_STEP + "&kc_locale=de", LAST_STEP + "&kc_locale=en"),
        languageLinksOfTheExpiredPageAt("/realms/basetool/broker/discord/endpoint"));
  }

  @Test
  void onALoginActionPathTheyStayOnTheExpiredPageAsKeycloakBuildsThem() throws IOException {
    List<String> links =
        languageLinksOfTheExpiredPageAt("/realms/basetool/login-actions/required-action");

    assertEquals(2, links.size());
    for (String link : links) {
      assertEquals("/auth/realms/basetool/login-actions/required-action", pathOf(link));
    }
  }

  @Test
  void withoutInternationalizationThePageOffersNoLanguages() throws IOException {
    when(realm.isInternationalizationEnabled()).thenReturn(false);

    renderTheExpiredPageAt("/realms/basetool/broker/discord/login");

    assertFalse(rendered.containsKey("locale"));
  }

  private List<String> languageLinksOfTheExpiredPageAt(String path) throws IOException {
    renderTheExpiredPageAt(path);
    LocaleBean locale = (LocaleBean) rendered.get("locale");
    return locale.getSupported().stream().map(LocaleBean.Locale::getUrl).sorted().toList();
  }

  private void renderTheExpiredPageAt(String path) throws IOException {
    when(uri.getPath()).thenReturn(path);
    new DeviceConsentLoginFormsProvider(session)
        .setAuthenticationSession(loginInProgress())
        .setActionUri(URI.create(LAST_STEP))
        .setExecution("e1")
        .createLoginExpiredPage();
  }

  private AuthenticationSessionModel loginInProgress() throws IOException {
    RootAuthenticationSessionModel root = mock(RootAuthenticationSessionModel.class);
    when(root.getId()).thenReturn("root");
    AuthenticationSessionModel login = mock(AuthenticationSessionModel.class);
    when(login.getParentSession()).thenReturn(root);
    when(login.getTabId()).thenReturn("t1");
    when(login.getProtocol()).thenReturn("openid-connect");
    when(login.getAction()).thenReturn(AuthenticationSessionModel.Action.AUTHENTICATE.name());
    LoginProtocol protocol = mock(LoginProtocol.class);
    when(protocol.getClientData(login)).thenReturn(new ClientData("https://app/", "code", "", "s"));
    when(session.getProvider(LoginProtocol.class, "openid-connect")).thenReturn(protocol);
    return login;
  }

  private static String pathOf(String link) {
    return URI.create(link).getPath();
  }
}
