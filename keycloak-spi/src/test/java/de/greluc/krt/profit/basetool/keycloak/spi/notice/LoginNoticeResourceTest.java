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

package de.greluc.krt.profit.basetool.keycloak.spi.notice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.keycloak.cookie.CookieProvider;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Tests {@link LoginNoticeResource} behind its factory: each notice renders as the theme's 403 page
 * from a request that carries no cookie and no authentication session.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LoginNoticeResourceTest {

  @Mock private KeycloakSession session;
  @Mock private KeycloakContext keycloakContext;
  @Mock private RealmModel realm;
  @Mock private LoginFormsProvider form;

  private final Response forbidden = Response.status(Response.Status.FORBIDDEN).build();

  @BeforeEach
  void renderInTheRealm() {
    when(session.getContext()).thenReturn(keycloakContext);
    when(keycloakContext.getRealm()).thenReturn(realm);
    when(session.getProvider(LoginFormsProvider.class)).thenReturn(form);
    when(form.setDetachedAuthSession()).thenReturn(form);
    when(form.setError(any())).thenReturn(form);
    when(form.createErrorPage(Response.Status.FORBIDDEN)).thenReturn(forbidden);
  }

  /**
   * Opens a notice the way the factory mounts it.
   *
   * @param pathSegment the notice's path segment
   * @param clientId the {@code client_id} query parameter, or {@code null}
   * @return the rendered page
   */
  private Response open(String pathSegment, String clientId) {
    LoginNoticeResource resource =
        (LoginNoticeResource)
            new LoginNoticeResourceProviderFactory().create(session).getResource();
    return resource.show(pathSegment, clientId);
  }

  @ParameterizedTest
  @EnumSource(LoginNotice.class)
  void rendersEachNoticeAsA403WithItsThemeMessage(LoginNotice notice) {
    Response page = open(notice.getPathSegment(), null);

    assertEquals(403, page.getStatus());
    verify(form).setDetachedAuthSession();
    verify(form).setError(notice.getMessageKey());
  }

  /** Every reload renders the page again: nothing is consumed and no cookie is read. */
  @Test
  void rendersTheSamePageOnEveryReloadWithoutACookie() {
    String segment = LoginNotice.DISCORD_MEMBERSHIP_DENIED.getPathSegment();

    assertEquals(403, open(segment, "basetool-frontend").getStatus());
    assertEquals(403, open(segment, "basetool-frontend").getStatus());

    verify(form, times(2)).setError("discordMembershipDenied");
    verify(session, never()).getProvider(CookieProvider.class);
  }

  @Test
  void anUnknownNoticeIsNotFound() {
    assertThrows(NotFoundException.class, () -> open("discordMembershipDenied", null));
    verify(form, never()).createErrorPage(any());
  }

  @Test
  void offersTheLinkBackToAnEnabledClient() {
    ClientModel client = mock(ClientModel.class);
    when(client.isEnabled()).thenReturn(true);
    when(realm.getClientByClientId("basetool-frontend")).thenReturn(client);

    open(LoginNotice.DISCORD_MEMBERSHIP_DENIED.getPathSegment(), "basetool-frontend");

    verify(keycloakContext).setClient(client);
  }

  @Test
  void offersNoLinkWithoutAnEnabledClient() {
    ClientModel disabled = mock(ClientModel.class);
    when(disabled.isEnabled()).thenReturn(false);
    when(realm.getClientByClientId("retired")).thenReturn(disabled);

    for (String clientId : List.of("retired", "unknown")) {
      open(LoginNotice.DISCORD_ACCOUNT_EXISTS.getPathSegment(), clientId);
    }
    open(LoginNotice.DISCORD_ACCOUNT_EXISTS.getPathSegment(), null);

    verify(keycloakContext, never()).setClient(any());
  }

  /** The URL a denial redirects to is the one the registered resource answers. */
  @ParameterizedTest
  @EnumSource(LoginNotice.class)
  void theLocationIsServedByTheRegisteredResource(LoginNotice notice) {
    URI location = notice.location(URI.create("https://sso.example.test/auth/"), "basetool", null);
    String[] segments = location.getPath().split("/");

    assertEquals(new LoginNoticeResourceProviderFactory().getId(), segments[segments.length - 2]);
    assertEquals(403, open(segments[segments.length - 1], null).getStatus());
  }
}
