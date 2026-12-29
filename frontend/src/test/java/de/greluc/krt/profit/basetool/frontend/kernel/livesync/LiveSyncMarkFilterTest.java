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

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.OrderUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Tests that {@link LiveSyncMarkFilter} marks a request before it is answered (REQ-FE-015). */
class LiveSyncMarkFilterTest {

  private final LiveSyncClock clock = new LiveSyncClock();
  private final LiveSyncMarkFilter filter = new LiveSyncMarkFilter(clock);

  @Test
  void aPage_getsTheMarkOfItsBeginningAsAnAttributeOnly() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<LiveSyncMark> duringTheRead = new AtomicReference<>();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders");

    filter.doFilter(request, response, (_, _) -> duringTheRead.set(clock.now()));

    Object attribute = request.getAttribute(LiveSyncMarkFilter.REQUEST_ATTRIBUTE);
    assertThat(attribute).isInstanceOf(String.class);
    LiveSyncMark mark = LiveSyncMark.parse((String) attribute);
    assertThat(mark).isNotNull();
    assertThat(mark.ticks()).isLessThanOrEqualTo(duringTheRead.get().ticks());
    assertThat(response.getHeader(LiveSyncMarkFilter.HEADER)).isNull();
  }

  @Test
  void aBackgroundAnswer_carriesTheMarkInItsHeader() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders");
    request.addHeader("X-Requested-With", "XMLHttpRequest");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (_, _) -> {});

    String header = response.getHeader(LiveSyncMarkFilter.HEADER);
    assertThat(header).isNotNull();
    assertThat(LiveSyncMark.parse(header)).isNotNull();
    assertThat(header).isEqualTo(request.getAttribute(LiveSyncMarkFilter.REQUEST_ATTRIBUTE));
  }

  @Test
  void itRunsBeforeEveryFilterThatReadsData() {
    assertThat(OrderUtils.getOrder(LiveSyncMarkFilter.class)).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
  }
}
