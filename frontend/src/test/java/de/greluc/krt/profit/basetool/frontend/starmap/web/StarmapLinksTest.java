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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapTerminalFacts;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Tests which places get a link to the starmap (REQ-MAP-034). */
class StarmapLinksTest {

  private static final UUID PLACE = UUID.fromString("0b1ec700-0000-4000-8000-000000000021");
  private static final UUID TERMINAL = UUID.fromString("0b1ec700-0000-4000-8000-000000000022");

  private final StarmapPageBackendClient client = mock(StarmapPageBackendClient.class);
  private final StarmapLinks links = new StarmapLinks(client);

  @BeforeEach
  void openRequest() {
    RequestContextHolder.setRequestAttributes(
        new ServletRequestAttributes(new MockHttpServletRequest()));
  }

  @AfterEach
  void closeRequest() {
    RequestContextHolder.resetRequestAttributes();
  }

  private static MapTerminalFacts terminal() {
    return new MapTerminalFacts(TERMINAL, "Admin", null, "COMMODITY");
  }

  @Test
  void onlyWhatTheMapShowsIsLinked() {
    when(client.starmap())
        .thenReturn(
            StarmapFixtures.of(
                StarmapFixtures.place(
                    PLACE, "ARC-L1", null, null, List.of(), List.of(terminal()), List.of())));

    assertThat(links.shows(PLACE)).isTrue();
    assertThat(links.shows(TERMINAL)).isFalse();
    assertThat(links.shows(null)).isFalse();
    assertThat(links.placeOfTerminal(TERMINAL)).isEqualTo(PLACE);
    assertThat(links.placeOfTerminal(PLACE)).isNull();
    assertThat(links.placeOfTerminal(null)).isNull();
    assertThat(links.showsAnyTerminal(List.of(PLACE, TERMINAL))).isTrue();
    assertThat(links.showsAnyTerminal(List.of())).isFalse();
  }

  @Test
  void aPageAsksOnceForAMapThatIsDown() {
    when(client.starmap()).thenThrow(new IllegalStateException("down"));

    assertThat(links.shows(PLACE)).isFalse();
    assertThat(links.shows(PLACE)).isFalse();
    verify(client, times(1)).starmap();

    openRequest();
    assertThat(links.shows(PLACE)).isFalse();
    verify(client, times(2)).starmap();
  }

  @Test
  void aNewMapReplacesTheKnownPlaces() {
    when(client.starmap())
        .thenReturn(
            StarmapFixtures.of(
                StarmapFixtures.place(
                    PLACE, "ARC-L1", null, null, List.of(), List.of(), List.of())),
            StarmapFixtures.of());

    assertThat(links.shows(PLACE)).isTrue();
    openRequest();
    assertThat(links.shows(PLACE)).isFalse();
  }
}
