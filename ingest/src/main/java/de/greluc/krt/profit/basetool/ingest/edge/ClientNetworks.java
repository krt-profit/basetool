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

package de.greluc.krt.profit.basetool.ingest.edge;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reduces a client address to the network the public catalogue limits count (REQ-CATX-017): an IPv4
 * address stands for itself ({@code /32}), an IPv6 address for its {@code /64}, since one IPv6
 * subscriber usually holds a whole {@code /64}.
 */
public final class ClientNetworks {

  /** The network of an address that is not an IP literal. */
  public static final String UNKNOWN = "unknown";

  /** The bytes of an IPv6 network prefix of 64 bits. */
  private static final int IPV6_PREFIX_BYTES = 8;

  private ClientNetworks() {}

  /**
   * Returns the network of the remote address Tomcat resolved; a host name is never looked up.
   *
   * @param remoteAddress the request's remote address, or {@code null}
   * @return the IPv4 address, the IPv6 {@code /64} in full notation such as {@code
   *     2001:db8:1:2:0:0:0:0/64}, or {@link #UNKNOWN}
   */
  public static @NotNull String of(@Nullable String remoteAddress) {
    if (remoteAddress == null) {
      return UNKNOWN;
    }
    int zone = remoteAddress.indexOf('%');
    InetAddress address;
    try {
      address = InetAddress.ofLiteral(zone < 0 ? remoteAddress : remoteAddress.substring(0, zone));
    } catch (IllegalArgumentException _) {
      return UNKNOWN;
    }
    if (address instanceof Inet4Address) {
      return address.getHostAddress();
    }
    byte[] bytes = address.getAddress();
    Arrays.fill(bytes, IPV6_PREFIX_BYTES, bytes.length, (byte) 0);
    try {
      return InetAddress.getByAddress(bytes).getHostAddress() + "/64";
    } catch (UnknownHostException _) {
      return UNKNOWN;
    }
  }
}
