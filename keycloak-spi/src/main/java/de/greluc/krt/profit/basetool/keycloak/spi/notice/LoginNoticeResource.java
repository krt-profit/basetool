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

import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.keycloak.OAuth2Constants;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakContext;
import org.keycloak.models.KeycloakSession;

/**
 * Shows a {@link LoginNotice} as the login theme's HTTP 403 error page: {@code GET
 * /realms/{realm}/basetool-notice/{notice}} (REQ-SEC-016, REQ-SEC-022).
 *
 * <p>Reads no cookie and needs no authentication session, so the page renders after a redirect
 * chain that began on discord.com and again on every reload. It shows only the fixed messages of
 * {@link LoginNotice}; the optional {@code client_id} of an enabled realm client adds the theme's
 * link back to that client.
 */
@RequiredArgsConstructor
public class LoginNoticeResource {

  /** The request's session; its context names the realm the notice renders in. */
  private final @NotNull KeycloakSession session;

  /**
   * Renders one notice.
   *
   * @param pathSegment the notice's path segment
   * @param clientId the client whose link back the page offers, or {@code null} for none
   * @return the localized error page with HTTP 403
   * @throws NotFoundException when no notice has that path segment
   */
  @GET
  @Path("{notice}")
  public @NotNull Response show(
      @PathParam("notice") @NotNull String pathSegment,
      @QueryParam(OAuth2Constants.CLIENT_ID) @Nullable String clientId) {
    LoginNotice notice =
        LoginNotice.fromPathSegment(pathSegment).orElseThrow(NotFoundException::new);
    KeycloakContext context = session.getContext();
    ClientModel client = clientId == null ? null : context.getRealm().getClientByClientId(clientId);
    if (client != null && client.isEnabled()) {
      context.setClient(client);
    }
    return session
        .getProvider(LoginFormsProvider.class)
        .setDetachedAuthSession()
        .setError(notice.getMessageKey())
        .createErrorPage(Response.Status.FORBIDDEN);
  }
}
