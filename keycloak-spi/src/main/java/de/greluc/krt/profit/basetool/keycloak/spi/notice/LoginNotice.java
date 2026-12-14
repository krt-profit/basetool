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

import jakarta.ws.rs.core.UriBuilder;
import java.net.URI;
import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.keycloak.OAuth2Constants;
import org.keycloak.services.Urls;

/**
 * A first-login denial that {@link LoginNoticeResource} shows: each has a fixed path segment under
 * {@code /realms/{realm}/basetool-notice/} and a fixed krt-theme login message.
 */
@Getter
@RequiredArgsConstructor
public enum LoginNotice {

  /** Not in the Discord guild, or in it without the KRT-Mitglied role (REQ-SEC-016). */
  DISCORD_MEMBERSHIP_DENIED("discord-membership-denied", "discordMembershipDenied"),

  /** A Basetool account already exists for the Discord identity; link it instead (REQ-SEC-022). */
  DISCORD_ACCOUNT_EXISTS("discord-account-exists", "discordAccountAlreadyExists");

  /** The last path segment of the notice's URL. */
  private final @NotNull String pathSegment;

  /** The krt-theme login message key the page shows. */
  private final @NotNull String messageKey;

  /**
   * Finds the notice a path segment names.
   *
   * @param pathSegment the last path segment of a notice URL
   * @return the notice, or empty when no notice has that segment
   */
  public static @NotNull Optional<LoginNotice> fromPathSegment(@Nullable String pathSegment) {
    return Arrays.stream(values())
        .filter(notice -> notice.pathSegment.equals(pathSegment))
        .findFirst();
  }

  /**
   * Builds the absolute URL of this notice.
   *
   * @param baseUri Keycloak's base URI, the one {@code /realms} hangs off
   * @param realmName the realm the notice renders in
   * @param clientId the client whose link back the page offers, or {@code null} for none
   * @return the notice URL; the realm name and the client id are percent-encoded
   */
  public @NotNull URI location(
      @NotNull URI baseUri, @NotNull String realmName, @Nullable String clientId) {
    UriBuilder builder = Urls.realmBase(baseUri).path("{realm}/{provider}/{notice}");
    if (clientId == null) {
      return builder.build(realmName, LoginNoticeResourceProviderFactory.PROVIDER_ID, pathSegment);
    }
    return builder
        .queryParam(OAuth2Constants.CLIENT_ID, "{client}")
        .build(realmName, LoginNoticeResourceProviderFactory.PROVIDER_ID, pathSegment, clientId);
  }
}
