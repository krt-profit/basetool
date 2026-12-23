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

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;

/** Ends a binary transfer over a real connection whose backend stops sending mid-body. */
class BackendStalledTransferTest {

  private static final Duration TRANSFER_BUDGET = Duration.ofMinutes(2);
  private static final Duration RELEASE_WAIT = Duration.ofSeconds(10);

  @Test
  void aDisconnectedOutputEndsTheTransferLongBeforeItsBudget() throws Exception {
    CountDownLatch backendMayFinish = new CountDownLatch(1);
    try (var handlers = Executors.newVirtualThreadPerTaskExecutor()) {
      HttpServer backend =
          HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      backend.setExecutor(handlers);
      backend.createContext(
          "/export",
          exchange -> {
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(new byte[16 * 1024]);
            exchange.getResponseBody().flush();
            try {
              backendMayFinish.await();
            } catch (InterruptedException _) {
              Thread.currentThread().interrupt();
            }
          });
      backend.start();
      try {
        WebClient transport =
            WebClient.builder()
                .baseUrl("http://127.0.0.1:" + backend.getAddress().getPort())
                .clientConnector(new ReactorClientHttpConnector())
                .build();
        BackendBinaryTransfer transfer =
            new BackendApiClient(
                    transport,
                    transport,
                    new SimpleMeterRegistry(),
                    new NoOpCacheManager(),
                    BackendCallPolicyFixture.create(TRANSFER_BUDGET))
                .download("/export", web -> web.get().uri("/export"));

        var attempt =
            handlers.submit(() ->
                transfer.writeTo(
                    new OutputStream() {
                      @Override
                      public void write(int value) throws IOException {
                        throw new IOException("synthetic disconnected output");
                      }
                    },
                    _ -> {}));

        assertThat(attempt)
            .failsWithin(RELEASE_WAIT)
            .withThrowableOfType(ExecutionException.class)
            .withCauseInstanceOf(BackendServiceException.class);
      } finally {
        backendMayFinish.countDown();
        backend.stop(0);
      }
    }
  }
}
