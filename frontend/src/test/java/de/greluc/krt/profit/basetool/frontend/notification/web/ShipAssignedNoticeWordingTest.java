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

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * The assignment notice of a mission unit reads, for a loaner, in the loaner wording, and for an
 * own ship, or a notice stored without a kind, as a ship, in both languages (REQ-HANGAR-005,
 * REQ-NOTIF-028).
 */
class ShipAssignedNoticeWordingTest {

  private static final String TYPE = "HANGAR_SHIP_ASSIGNED";
  private static final String GERMAN_SHIP =
      "Dein Schiff Polaris wurde im Einsatz Op Aurora der Einheit Alpha zugeteilt (Start 20:00)";
  private static final String ENGLISH_SHIP =
      "Your ship Polaris was assigned to the unit Alpha in the mission Op Aurora (start 20:00)";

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

  private static Map<String, String> assigned(@Nullable String kind) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("shipType", "Polaris");
    params.put("mission", "Op Aurora");
    params.put("unit", "Alpha");
    params.put("start", "20:00");
    if (kind != null) {
      params.put("kindCode", kind);
    }
    return params;
  }

  @Test
  void anAssignedLoanerReadsAsTheMembersLoaner() {
    assertEquals(
        "Dein Loaner Polaris wurde im Einsatz Op Aurora der Einheit Alpha zugeteilt (Start 20:00)",
        controller().render(TYPE, assigned("LOANER"), Locale.GERMAN));
    assertEquals(
        "Your loaner Polaris was assigned to the unit Alpha in the mission Op Aurora (start 20:00)",
        controller().render(TYPE, assigned("LOANER"), Locale.ENGLISH));
  }

  @Test
  void anAssignedShipKeepsTheShipWording() {
    assertEquals(GERMAN_SHIP, controller().render(TYPE, assigned("SHIP"), Locale.GERMAN));
    assertEquals(ENGLISH_SHIP, controller().render(TYPE, assigned("SHIP"), Locale.ENGLISH));
  }

  @Test
  void aNoticeStoredWithoutAKindReadsAsAShip() {
    assertEquals(GERMAN_SHIP, controller().render(TYPE, assigned(null), Locale.GERMAN));
    assertEquals(ENGLISH_SHIP, controller().render(TYPE, assigned(null), Locale.ENGLISH));
  }
}
