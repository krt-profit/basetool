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

/** Covers the text of the notice about lost loadouts for one and for several (REQ-LOADOUT-055). */
class LoadoutsLostNoticeWordingTest {

  private static final String TYPE = "HANGAR_LOADOUTS_LOST";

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
  void oneLoadout_readsInTheSingular() {
    Map<String, String> params = Map.of("markCode", "ONE", "ships", "Gladius", "loadouts", "1");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo("Aus deinem Hangar entfernt: Gladius. Damit wurde 1 Loadout gelöscht.");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("Removed from your hangar: Gladius. 1 loadout was deleted with it.");
  }

  @Test
  void severalLoadouts_readInThePlural() {
    Map<String, String> params =
        Map.of("markCode", "SEVERAL", "ships", "Arrow, Gladius", "loadouts", "3");

    assertThat(controller().render(TYPE, params, Locale.GERMAN))
        .isEqualTo("Aus deinem Hangar entfernt: Arrow, Gladius. Damit wurden 3 Loadouts gelöscht.");
    assertThat(controller().render(TYPE, params, Locale.ENGLISH))
        .isEqualTo("Removed from your hangar: Arrow, Gladius. 3 loadouts were deleted with it.");
  }
}
