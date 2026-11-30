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
 * An admin's change of a member's loaner reads in the loaner wording of REQ-HANGAR-008, which the
 * leading {@code kindCode} picks, hiding and showing included; a ship keeps the ship wording
 * (REQ-HANGAR-042, REQ-HANGAR-044).
 */
class LoanerChangedByAdminNoticeWordingTest {

  private static final String TYPE = "HANGAR_CHANGED_BY_ADMIN";

  private static final String BULK_TYPE = "HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN";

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

  private static Map<String, String> notice(boolean loaner, @NotNull String changeCode) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("kindCode", loaner ? "LOANER" : "SHIP");
    params.put("actor", "Admiral");
    params.put("changeCode", changeCode);
    params.put("shipType", "Polaris");
    return params;
  }

  @Test
  void anEditOfALoanerReadsAsALoaner() {
    Map<String, String> params = notice(true, "UPDATED");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo("Admiral hat in deinem Hangar einen Loaner geändert: Polaris");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("Admiral changed a loaner in your hangar: Polaris");
  }

  @Test
  void aUnitChangeOfALoanerReadsAsALoaner() {
    Map<String, String> params = notice(true, "ORG_UNIT_CHANGED");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo(
            "Admiral hat in deinem Hangar einen Loaner einer anderen oder keiner Einheit"
                + " zugeordnet: Polaris");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("Admiral changed the unit of a loaner in your hangar: Polaris");
  }

  @Test
  void hidingAndShowingALoanerReadAsALoaner() {
    assertThat(controller().render(TYPE, notice(true, "HIDDEN"), Locale.GERMAN))
        .isEqualTo("Admiral hat in deinem Hangar einen Loaner ausgeblendet: Polaris");
    assertThat(controller().render(TYPE, notice(true, "SHOWN"), Locale.ENGLISH))
        .isEqualTo("Admiral showed a loaner in your hangar: Polaris");
  }

  @Test
  void hidingOrShowingSeveralLoanersNamesTheCount() {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("actor", "Admiral");
    params.put("changeCode", "HIDDEN");
    params.put("count", "3");

    assertThat(controller().render(BULK_TYPE, params, Locale.GERMAN))
        .isEqualTo("Admiral hat 3 Loaner in deinem Hangar ausgeblendet");
    assertThat(controller().render(BULK_TYPE, params, Locale.ENGLISH))
        .isEqualTo("Admiral hid 3 loaners in your hangar");
  }

  @Test
  void aShipKeepsTheShipWording() {
    assertThat(controller().render(TYPE, notice(false, "UPDATED"), Locale.GERMAN))
        .isEqualTo("Admiral hat in deinem Hangar ein Schiff geändert: Polaris");
  }
}
