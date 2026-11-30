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

package de.greluc.krt.profit.basetool.frontend.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendSideChannels;
import de.greluc.krt.profit.basetool.frontend.kernel.security.SecurityConfig;
import de.greluc.krt.profit.basetool.frontend.kernel.security.SessionGates;
import de.greluc.krt.profit.basetool.frontend.notification.client.NotificationBackendClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * The notice of a catalogue trigger that changed a member's hangar names only the lists it carries,
 * picked by its {@code markCode}, in both languages (REQ-HANGAR-030, REQ-NOTIF-028).
 */
class HangarChangedByCatalogueNoticeWordingTest {

  private static final String TYPE = "HANGAR_CHANGED_BY_CATALOGUE";

  private static NotificationPageController controller() {
    ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    messages.setBasenames("messages");
    messages.setDefaultEncoding(StandardCharsets.UTF_8.name());
    messages.setFallbackToSystemLocale(false);
    return new NotificationPageController(
        mock(NotificationBackendClient.class),
        messages,
        new BackendSideChannels(mock(WebClient.class), null),
        mock(OAuth2AuthorizedClientManager.class),
        new NotificationRelays(new SimpleMeterRegistry()),
        SecurityConfig.roleHierarchy(),
        new SessionGates(List.of()));
  }

  private static Map<String, String> notice(
      @NotNull String markCode, @NotNull String conceptShips, @NotNull String flightReady) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("markCode", markCode);
    params.put("conceptShips", conceptShips);
    params.put("flightReady", flightReady);
    return params;
  }

  @Test
  void typesNowConceptShipsNameTheirShipsChanges() {
    Map<String, String> params = notice("CONCEPT_SHIP", "Javelin, Kraken", "");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo(
            "Der Schiffskatalog führt Javelin, Kraken jetzt als Konzeptschiff: Deine Schiffe davon"
                + " stehen auf Herkunft Pledge und sind nicht mehr ausgerüstet");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo(
            "The ship catalogue now lists Javelin, Kraken as a concept ship: your ships concerned"
                + " are set to origin Pledge and no longer marked fitted");
  }

  @Test
  void typesNowFlightReadyNameOnlyThemselves() {
    Map<String, String> params = notice("FLIGHT_READY", "", "Javelin");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo("Der Schiffskatalog führt Javelin jetzt als flugbereit");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("The ship catalogue now lists Javelin as flight ready");
  }

  @Test
  void bothListsReadInOneNotice() {
    Map<String, String> params = notice("BOTH", "Kraken", "Javelin");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo(
            "Der Schiffskatalog führt Kraken jetzt als Konzeptschiff (deine Schiffe davon stehen"
                + " auf Herkunft Pledge und sind nicht mehr ausgerüstet) und Javelin als"
                + " flugbereit");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo(
            "The ship catalogue now lists Kraken as a concept ship (your ships concerned are set to"
                + " origin Pledge and no longer marked fitted) and Javelin as flight ready");
  }

  @Test
  void loanersAloneNameOnlyTheLoaners() {
    Map<String, String> params = notice("LOANERS_ADDED", "", "");
    params.put("loanersAdded", "Mole, Polaris");
    params.put("loanersRemoved", "");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo("Der Schiffskatalog gibt dir neue Loaner: Mole, Polaris");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("The ship catalogue grants you new loaners: Mole, Polaris");
  }

  @Test
  void typesAndLoanersReadInOneNotice() {
    Map<String, String> params = notice("CONCEPT_SHIP_LOANERS", "Kraken", "");
    params.put("loanersAdded", "Polaris");
    params.put("loanersRemoved", "Arrow");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo(
            "Der Schiffskatalog führt Kraken jetzt als Konzeptschiff: Deine Schiffe davon stehen"
                + " auf Herkunft Pledge und sind nicht mehr ausgerüstet. Neue Loaner: Polaris."
                + " Entfallene Loaner: Arrow");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo(
            "The ship catalogue now lists Kraken as a concept ship: your ships concerned are set to"
                + " origin Pledge and no longer marked fitted. New loaners: Polaris. Loaners gone:"
                + " Arrow");
  }

  @Test
  void everyCombinationOfTheListsRendersWithoutAnOpenPlaceholder() {
    for (String types : List.of("", "CONCEPT_SHIP", "FLIGHT_READY", "BOTH")) {
      for (String loaners : List.of("", "LOANERS_ADDED", "LOANERS_REMOVED", "LOANERS")) {
        if (types.isEmpty() && loaners.isEmpty()) {
          continue;
        }
        String code =
            types.isEmpty() || loaners.isEmpty() ? types + loaners : types + "_" + loaners;
        Map<String, String> params = notice(code, "Kraken", "Javelin");
        params.put("loanersAdded", "Polaris");
        params.put("loanersRemoved", "Arrow");
        for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
          assertThat(controller().render(TYPE, params, locale))
              .as("%s in %s", code, locale)
              .doesNotContain("{")
              .doesNotContain("Notification");
        }
      }
    }
  }
}
