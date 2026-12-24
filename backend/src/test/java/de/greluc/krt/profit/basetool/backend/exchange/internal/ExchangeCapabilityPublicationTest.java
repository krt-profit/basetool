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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every capability the registry can grant is offered by the application form and has a consent line
 * in the realm that the login theme words in both languages (REQ-XCH-004, REQ-LXCH-002).
 */
class ExchangeCapabilityPublicationTest {

  private static final Path FORM =
      Path.of("../.github/ISSUE_TEMPLATE/exchange-client-application.yml");
  private static final Path REALM = Path.of("../docker/sandbox/keycloak/realm-basetool.json");
  private static final Path THEME = Path.of("../keycloak-theme/krt-theme/login/messages");

  private static final Pattern FORM_SCOPE =
      Pattern.compile("(?m)^\\s*- label: (exchange\\.[a-z.]+)\\s*$");
  private static final Pattern CONSENT_KEY = Pattern.compile("\\$\\{(\\w+)}");

  @Test
  void theApplicationFormOffersEveryCapability() throws IOException {
    Set<String> offered = new TreeSet<>();
    Matcher matcher = FORM_SCOPE.matcher(Files.readString(FORM, StandardCharsets.UTF_8));
    while (matcher.find()) {
      offered.add(matcher.group(1));
    }

    assertThat(offered).containsExactlyElementsOf(everyScope());
  }

  @ParameterizedTest
  @ValueSource(strings = {"messages_de.properties", "messages_en.properties"})
  void everyCapabilityHasAConsentLineTheThemeWords(@NotNull String bundle) throws IOException {
    String messages = Files.readString(THEME.resolve(bundle), StandardCharsets.UTF_8);
    Map<String, String> consentKeys = consentKeys();

    assertThat(consentKeys.keySet()).containsExactlyElementsOf(everyScope());
    assertThat(consentKeys)
        .allSatisfy(
            (scope, key) -> assertThat(messages).as(scope).containsPattern("(?m)^" + key + "=\\S"));
  }

  /**
   * Lists the scopes of every capability.
   *
   * @return the scopes, sorted
   */
  private static @NotNull Set<String> everyScope() {
    Set<String> scopes = new TreeSet<>();
    Arrays.stream(ExchangeCapability.values()).forEach(c -> scopes.add(c.getScope()));
    return scopes;
  }

  /**
   * Reads the message key of each exchange scope's consent line from the sandbox realm, which the
   * realm provisioner writes.
   *
   * @return the key by scope
   * @throws IOException if the realm cannot be read
   */
  private static @NotNull Map<String, String> consentKeys() throws IOException {
    JsonNode realm =
        JsonMapper.builder().build().readTree(Files.readString(REALM, StandardCharsets.UTF_8));
    Map<String, String> keys = new TreeMap<>();
    for (JsonNode scope : realm.path("clientScopes")) {
      String name = scope.path("name").asString();
      if (name.startsWith("exchange.")) {
        String text = scope.path("attributes").path("consent.screen.text").asString();
        Matcher matcher = CONSENT_KEY.matcher(text);
        assertThat(matcher.matches()).as(name + " consent line " + text).isTrue();
        keys.put(name, matcher.group(1));
      }
    }
    return keys;
  }
}
