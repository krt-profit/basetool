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

package de.greluc.krt.profit.basetool.keycloak.spi.discord;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Tests {@link DiscordHttp#isDiscordApi(String)}: only the public Discord API over HTTPS. */
class DiscordHttpTest {

  @Test
  void acceptsThePublicDiscordApiOverHttps() {
    assertTrue(DiscordHttp.isDiscordApi(DiscordIdentityProvider.API_BASE_URL));
    assertTrue(DiscordHttp.isDiscordApi("https://discord.com:443/api/v10"));
    assertTrue(DiscordHttp.isDiscordApi("  https://DISCORD.com/api/v10  "));
  }

  @Test
  void refusesEveryOtherTarget() {
    assertFalse(DiscordHttp.isDiscordApi("http://discord.com/api/v10"));
    assertFalse(DiscordHttp.isDiscordApi("https://discord.com.example.test/api/v10"));
    assertFalse(DiscordHttp.isDiscordApi("https://example.test/api/v10"));
    assertFalse(DiscordHttp.isDiscordApi("https://user@discord.com/api/v10"));
    assertFalse(DiscordHttp.isDiscordApi("https://discord.com:8443/api/v10"));
    assertFalse(DiscordHttp.isDiscordApi("http://127.0.0.1:8080/api"));
    assertFalse(DiscordHttp.isDiscordApi("not a url"));
    assertFalse(DiscordHttp.isDiscordApi(""));
    assertFalse(DiscordHttp.isDiscordApi(null));
  }
}
