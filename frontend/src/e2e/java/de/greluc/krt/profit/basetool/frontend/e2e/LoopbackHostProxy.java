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

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadFactory;
import org.jetbrains.annotations.NotNull;

/**
 * A SOCKS5 proxy on the loopback that leads one host name to the loopback and every other name
 * where it belongs. WebKit has no option that maps a host name, but it leaves the lookup to such a
 * proxy.
 *
 * <p>It speaks the part of RFC 1928 a browser needs: no sign-in and the {@code CONNECT} command.
 */
final class LoopbackHostProxy {

  private static final int VERSION = 5;
  private static final int CONNECT = 1;
  private static final int IPV4 = 1;
  private static final int NAME = 3;
  private static final int IPV6 = 4;
  private static final int IPV4_LENGTH = 4;
  private static final int IPV6_LENGTH = 16;
  private static final byte[] NO_SIGN_IN = {VERSION, 0};

  /**
   * Platform threads: on Windows a virtual thread that waits to write to a socket is never woken
   * while another virtual thread waits to read from it, as the two directions of a connection do.
   */
  private static final ThreadFactory THREADS = Thread.ofPlatform().daemon().factory();

  private final ServerSocket server;
  private final String mapped;

  private LoopbackHostProxy(@NotNull ServerSocket server, @NotNull String mapped) {
    this.server = server;
    this.mapped = mapped;
  }

  /**
   * Starts a proxy that runs until the test JVM ends.
   *
   * @param mapped the host name that leads to the loopback
   * @return its address, as the proxy option of a browser takes it
   * @throws UncheckedIOException if no port is free
   */
  @NotNull
  static String start(@NotNull String mapped) {
    try {
      ServerSocket server = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
      THREADS.newThread(new LoopbackHostProxy(server, mapped)::accept).start();
      return "socks5://127.0.0.1:" + server.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException("The proxy for WebKit found no free port", e);
    }
  }

  private void accept() {
    try {
      while (true) {
        Socket client = server.accept();
        THREADS.newThread(() -> serve(client)).start();
      }
    } catch (IOException _) {
      return;
    }
  }

  private void serve(@NotNull Socket client) {
    try (client;
        DataInputStream in = new DataInputStream(client.getInputStream())) {
      in.readUnsignedByte();
      in.skipNBytes(in.readUnsignedByte());
      client.getOutputStream().write(NO_SIGN_IN);
      in.readUnsignedByte();
      final int command = in.readUnsignedByte();
      in.readUnsignedByte();
      InetAddress address = addressIn(in);
      int port = in.readUnsignedShort();
      if (command != CONNECT) {
        return;
      }
      try (Socket target = new Socket(address, port)) {
        client.getOutputStream().write(new byte[] {VERSION, 0, 0, IPV4, 0, 0, 0, 0, 0, 0});
        Thread answers = THREADS.newThread(() -> pass(target, client));
        answers.start();
        pass(client, target);
        answers.join();
      }
    } catch (IOException _) {
      return;
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }

  @NotNull
  private InetAddress addressIn(@NotNull DataInputStream in) throws IOException {
    int kind = in.readUnsignedByte();
    return switch (kind) {
      case IPV4 -> InetAddress.getByAddress(in.readNBytes(IPV4_LENGTH));
      case IPV6 -> InetAddress.getByAddress(in.readNBytes(IPV6_LENGTH));
      case NAME -> {
        String name = new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.US_ASCII);
        yield mapped.equals(name) ? InetAddress.getLoopbackAddress() : InetAddress.getByName(name);
      }
      default -> throw new IOException("Unknown kind of address: " + kind);
    };
  }

  private static void pass(@NotNull Socket from, @NotNull Socket to) {
    try {
      InputStream in = from.getInputStream();
      in.transferTo(to.getOutputStream());
      to.shutdownOutput();
    } catch (IOException _) {
      close(from);
      close(to);
    }
  }

  private static void close(@NotNull Socket socket) {
    try {
      socket.close();
    } catch (IOException _) {
      return;
    }
  }
}
