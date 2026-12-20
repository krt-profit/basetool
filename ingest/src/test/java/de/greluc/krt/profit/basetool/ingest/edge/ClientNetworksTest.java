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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The network a public catalogue limit counts (REQ-CATX-017): an IPv4 address itself, an IPv6
 * address its {@code /64} whatever its spelling, and never a looked-up host name.
 */
class ClientNetworksTest {

  @Test
  void anIpv4AddressIsItsOwnNetwork() {
    assertThat(ClientNetworks.of("203.0.113.7")).isEqualTo("203.0.113.7");
    assertThat(ClientNetworks.of("203.0.113.8")).isNotEqualTo(ClientNetworks.of("203.0.113.7"));
  }

  @Test
  void anIpv4MappedIpv6AddressIsTheIpv4Address() {
    assertThat(ClientNetworks.of("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
  }

  @Test
  void everyAddressOfOneIpv6Slash64IsOneNetworkWhateverItsSpelling() {
    String network = ClientNetworks.of("2001:db8:1:2::1");

    assertThat(network).isEqualTo("2001:db8:1:2:0:0:0:0/64");
    assertThat(ClientNetworks.of("2001:0db8:0001:0002:ffff:ffff:ffff:ffff")).isEqualTo(network);
    assertThat(ClientNetworks.of("2001:DB8:1:2:abcd::9")).isEqualTo(network);
    assertThat(ClientNetworks.of("fe80::1%eth0")).isEqualTo("fe80:0:0:0:0:0:0:0/64");
  }

  @Test
  void theNeighbouringIpv6Slash64IsAnotherNetwork() {
    assertThat(ClientNetworks.of("2001:db8:1:3::1"))
        .isNotEqualTo(ClientNetworks.of("2001:db8:1:2::1"));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "localhost", "example.org", "999.1.1.1", "2001:db8::zz", "unknown"})
  void anythingButAnIpLiteralIsUnknown(String remoteAddress) {
    assertThat(ClientNetworks.of(remoteAddress)).isEqualTo(ClientNetworks.UNKNOWN);
  }
}
