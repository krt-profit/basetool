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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.apache.coyote.http2.Http2Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies the frontend's backend pools against the {@link Http2Protocol} defaults on the
 * classpath: an idle connection is dropped before the backend drops it, and the SSE relay never
 * asks one connection for more streams than Tomcat admits.
 */
class WebClientBackendPoolIdleBoundTest {

  /**
   * How much shorter than the peer's keep-alive the pool's bound has to be. A margin rather than a
   * mere inequality: the two clocks start at different moments and neither side's timer is exact,
   * so "shorter by a millisecond" would still race. Half the peer's window is the smallest ratio
   * that is obviously not a coincidence.
   */
  private static final double REQUIRED_MARGIN_FACTOR = 2.0d;

  @Test
  @DisplayName("the pool evicts an idle backend connection well before Tomcat closes it")
  void poolIdleBoundStaysWellUnderTheBackendKeepAlive() {
    Duration tomcatKeepAlive = Duration.ofMillis(new Http2Protocol().getKeepAliveTimeout());
    Duration poolIdleBound = WebClientConfig.BACKEND_POOL_MAX_IDLE_TIME;

    assertThat(poolIdleBound)
        .as(
            "the backend-facing pool must evict an idle connection at most 1/%s of Tomcat's"
                + " %s keep-alive (currently %s) — equal bounds are a collision, not an alignment",
            REQUIRED_MARGIN_FACTOR, tomcatKeepAlive, poolIdleBound)
        .isLessThanOrEqualTo(
            Duration.ofMillis((long) (tomcatKeepAlive.toMillis() / REQUIRED_MARGIN_FACTOR)));
  }

  @Test
  @DisplayName("the SSE relay opens no more streams on a connection than Tomcat admits")
  void sseStreamsPerConnectionStayWithinTomcatsStreamLimit() {
    assertThat((long) WebClientConfig.SSE_STREAMS_PER_CONNECTION)
        .isPositive()
        .isLessThanOrEqualTo(new Http2Protocol().getMaxConcurrentStreams());
    assertThat(WebClientConfig.SSE_MAX_STREAMS % WebClientConfig.SSE_STREAMS_PER_CONNECTION)
        .as("the stream budget fills whole connections")
        .isZero();
  }
}
