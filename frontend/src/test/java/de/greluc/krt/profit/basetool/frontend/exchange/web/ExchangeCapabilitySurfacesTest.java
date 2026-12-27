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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.architecture.RepositoryPaths;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every capability of the registry has its scope in the realm provisioner, its line on the consent
 * page, its entry on the admin page and its box on the application form (REQ-XCH-004,
 * REQ-TXCH-002).
 */
class ExchangeCapabilitySurfacesTest {

  /** A {@code ("scope", "consent message key")} pair of the provisioner. */
  private static final Pattern PROVISIONED =
      Pattern.compile("\\(\"(exchange\\.[a-z.]+)\", \"(xchConsent\\w+)\"\\)");

  private static final Pattern FORM_OPTION =
      Pattern.compile("(?m)^\\s+- label: (exchange\\.[a-z.]+)$");

  @Test
  void theAdminPageOffersEveryCapabilityOfTheRegistry() throws IOException {
    assertThat(AdminExchangeClientsPageController.CAPABILITIES)
        .containsExactlyInAnyOrderElementsOf(registryScopes());
  }

  @Test
  void theProvisionerCreatesAScopeForEveryCapability() throws IOException {
    assertThat(consentKeys().keySet()).containsExactlyInAnyOrderElementsOf(registryScopes());
  }

  @Test
  void theApplicationFormOffersEveryCapability() throws IOException {
    List<String> offered = new ArrayList<>();
    Matcher option =
        FORM_OPTION.matcher(read(".github/ISSUE_TEMPLATE/exchange-client-application.yml"));
    while (option.find()) {
      offered.add(option.group(1));
    }
    assertThat(offered).containsExactlyInAnyOrderElementsOf(registryScopes());
  }

  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void theConsentPageHasALineForEveryScope(String language) throws IOException {
    Properties messages = new Properties();
    try (Reader reader =
        Files.newBufferedReader(
            RepositoryPaths.resolve(
                "keycloak-theme/krt-theme/login/messages/messages_" + language + ".properties"))) {
      messages.load(reader);
    }
    assertThat(consentKeys().values())
        .allSatisfy(key -> assertThat(messages.getProperty(key)).as(key).isNotBlank());
  }

  /**
   * Reads the scopes and their consent message keys from the realm provisioner.
   *
   * @return the message key per scope, in the provisioner's order
   * @throws IOException when the provisioner cannot be read
   */
  private static @NotNull Map<String, String> consentKeys() throws IOException {
    Map<String, String> keys = new LinkedHashMap<>();
    Matcher pair = PROVISIONED.matcher(read("scripts/provision-keycloak-realm.py"));
    while (pair.find()) {
      keys.put(pair.group(1), pair.group(2));
    }
    return keys;
  }

  /**
   * Reads the registry's capabilities from the backend's committed OpenAPI document.
   *
   * @return the scopes
   * @throws IOException when the document cannot be read
   */
  private static @NotNull List<String> registryScopes() throws IOException {
    List<String> scopes = new ArrayList<>();
    for (JsonNode scope :
        JsonMapper.shared()
            .readTree(read("backend/src/main/resources/api/openapi.json"))
            .at("/components/schemas/ExchangeClientCreateRequest/properties/capabilities")
            .at("/items/enum")) {
      scopes.add(scope.asString());
    }
    assertThat(scopes).isNotEmpty();
    return scopes;
  }

  private static @NotNull String read(@NotNull String repositoryRelative) throws IOException {
    return Files.readString(RepositoryPaths.resolve(repositoryRelative));
  }
}
