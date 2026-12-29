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

package de.greluc.krt.profit.basetool.frontend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Keycloak's page frame shows a page's title as its heading, so the page itself adds none. */
class KeycloakThemeHeadingTest {

  /**
   * The two pages of a device login name what they are about once.
   *
   * @param page the page template
   * @throws IOException if the template cannot be read
   */
  @ParameterizedTest
  @ValueSource(strings = {"login-oauth-grant.ftl", "login-oauth2-device-verify-user-code.ftl"})
  void aPageOfTheDeviceLoginRepeatsNoHeading(String page) throws IOException {
    String template =
        Files.readString(
            RepositoryPaths.resolve("keycloak-theme/krt-theme/login/" + page),
            StandardCharsets.UTF_8);

    assertThat(template).contains("<#if section = \"header\">").doesNotContain("<h1");
  }
}
