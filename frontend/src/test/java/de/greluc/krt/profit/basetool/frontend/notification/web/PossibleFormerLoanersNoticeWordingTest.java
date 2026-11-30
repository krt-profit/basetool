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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * The notice of possible former loaners names the newly held loaner types and points to „Meine
 * Schiffe", in both languages (REQ-HANGAR-043).
 */
class PossibleFormerLoanersNoticeWordingTest {

  private static final String TYPE = "HANGAR_POSSIBLE_FORMER_LOANERS";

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

  @Test
  void namesTheLoanerTypesAndAsksTheMemberToCheckTheShips() {
    Map<String, String> params = Map.of("loanerTypes", "Mole, Polaris");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo(
            "Du hältst jetzt diese Loaner: Mole, Polaris. In deinem Hangar stehen Schiffe dieser"
                + " Typen, die ein früherer Import ohne Pledge-Nummer angelegt hat: Vermutlich"
                + " waren es Loaner. Prüfe sie in „Meine Schiffe“ und lösche sie, wenn sie dir"
                + " nicht gehören.");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo(
            "You now hold these loaners: Mole, Polaris. Your hangar holds ships of these types"
                + " that an earlier import created without a pledge number: they were probably"
                + " loaners. Check them in “My ships” and delete them if you do not own them.");
  }
}
