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

package de.greluc.krt.profit.basetool.frontend.e2e;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;

/** Checks without a stack and without a browser that the proxy of WebKit passes on every answer. */
@Tag("e2e")
class LoopbackHostProxyE2eTest {

  private static final String MAPPED = "host.docker.internal";

  /** More than the buffers of the four sockets between server and reader hold. */
  private static final int ANSWER_BYTES = 32 * 1024 * 1024;

  /** Not every connection of a proxy that loses the wake-up of its writer stalls. */
  private static final int CONNECTIONS = 5;

  private static final Duration STANDSTILL = Duration.ofMillis(300);
  private static final Duration LIMIT = Duration.ofSeconds(20);

  /**
   * Asks through the proxy, lets the answer run until the proxy can pass on no more, reads it only
   * then and gets all of it.
   */
  @RepeatedTest(CONNECTIONS)
  void anAnswerArrivesWholeWhenItsReaderStartsLate() throws Exception {
    try (ServerSocketChannel server =
            ServerSocketChannel.open()
                .bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        Socket reader = new Socket(proxy())) {
      reader.setSoTimeout((int) LIMIT.toMillis());
      reader.connect(
          InetSocketAddress.createUnresolved(MAPPED, server.socket().getLocalPort()),
          (int) LIMIT.toMillis());
      try (SocketChannel answering = server.accept()) {
        reader.getOutputStream().write(1);
        assertEquals(1, answering.read(ByteBuffer.allocate(1)), "the request must arrive");
        AtomicLong sent = new AtomicLong();
        Thread sender = Thread.ofPlatform().daemon().start(() -> send(answering, sent));
        awaitStandstill(sent);

        int received = reader.getInputStream().readNBytes(ANSWER_BYTES).length;

        assertEquals(ANSWER_BYTES, received, "the reader must get the whole answer");
        sender.join(LIMIT);
        assertEquals(ANSWER_BYTES, sent.get(), "the server must get rid of the whole answer");
      }
    }
  }

  /** Waits until the server has sent something and nothing more leaves it. */
  private static void awaitStandstill(@NotNull AtomicLong sent) {
    AtomicLong before = new AtomicLong();
    await()
        .atMost(LIMIT)
        .during(STANDSTILL)
        .until(() -> before.getAndSet(sent.get()) == sent.get() && sent.get() > 0);
  }

  private static void send(@NotNull SocketChannel to, @NotNull AtomicLong sent) {
    ByteBuffer part = ByteBuffer.allocate(64 * 1024);
    try {
      while (sent.get() < ANSWER_BYTES) {
        part.clear();
        while (part.hasRemaining()) {
          sent.addAndGet(to.write(part));
        }
      }
    } catch (IOException _) {
      return;
    }
  }

  @NotNull
  private static Proxy proxy() {
    URI address = URI.create(LoopbackHostProxy.start(MAPPED));
    return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(address.getHost(), address.getPort()));
  }
}
