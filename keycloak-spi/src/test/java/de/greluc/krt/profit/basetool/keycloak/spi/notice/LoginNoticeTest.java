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

import java.net.URI;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Tests {@link LoginNotice}: its path segments, its theme keys and the URL it builds. */
class LoginNoticeTest {

  private static final URI BASE = URI.create("https://sso.example.test/auth/");

  @Test
  void theNoticesCarryTheKrtThemeKeysOfTheGate() {
    assertEquals("discordMembershipDenied", LoginNotice.DISCORD_MEMBERSHIP_DENIED.getMessageKey());
    assertEquals("discordAccountAlreadyExists", LoginNotice.DISCORD_ACCOUNT_EXISTS.getMessageKey());
  }

  @Test
  void everyNoticeHasItsOwnPathSegment() {
    Set<String> segments =
        Arrays.stream(LoginNotice.values())
            .map(LoginNotice::getPathSegment)
            .collect(Collectors.toSet());

    assertEquals(LoginNotice.values().length, segments.size());
  }

  @ParameterizedTest
  @EnumSource(LoginNotice.class)
  void aPathSegmentNamesItsNotice(LoginNotice notice) {
    assertEquals(Optional.of(notice), LoginNotice.fromPathSegment(notice.getPathSegment()));
  }

  @Test
  void anUnknownOrMissingPathSegmentNamesNoNotice() {
    assertEquals(Optional.empty(), LoginNotice.fromPathSegment("discordMembershipDenied"));
    assertEquals(Optional.empty(), LoginNotice.fromPathSegment(null));
  }

  @Test
  void theLocationNamesRealmResourceAndNotice() {
    assertEquals(
        URI.create(
            "https://sso.example.test/auth/realms/basetool/basetool-notice/discord-account-exists"),
        LoginNotice.DISCORD_ACCOUNT_EXISTS.location(BASE, "basetool", null));
  }

  @Test
  void theLocationCarriesTheClientIdForTheLinkBack() {
    assertEquals(
        URI.create(
            "https://sso.example.test/auth/realms/basetool/basetool-notice/"
                + "discord-membership-denied?client_id=basetool-frontend"),
        LoginNotice.DISCORD_MEMBERSHIP_DENIED.location(BASE, "basetool", "basetool-frontend"));
  }

  /**
   * A client id is a form-encoded value, never a URI template and never a second parameter; the
   * resource's {@code @QueryParam} decodes it back.
   */
  @Test
  void theLocationEncodesTheClientId() {
    URI location = LoginNotice.DISCORD_MEMBERSHIP_DENIED.location(BASE, "basetool", "a b&c={x}");

    assertEquals("client_id=a+b%26c%3D%7Bx%7D", location.getRawQuery());
  }
}
