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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The address of a filtered list gives back every filter value unchanged. */
class ListAddressTest {

  @ParameterizedTest
  @ValueSource(
      strings = {"A+B", "Kohle & Stahl", "50% rein", "#1", "Med Pen", "Größe", "a=b", "{q}", "?"})
  void aServletReadsTheValueBackUnchanged(String term) {
    URI address = URI.create(ListAddress.of("/list").with("q", term).with("page", 2).toString());

    assertThat(address.getPath()).isEqualTo("/list");
    assertThat(address.getFragment()).isNull();
    String[] parameters = address.getRawQuery().split("&");
    assertThat(parameters).hasSize(2);
    assertThat(URLDecoder.decode(parameters[0], StandardCharsets.UTF_8)).isEqualTo("q=" + term);
    assertThat(parameters[1]).isEqualTo("page=2");
  }

  @Test
  void aFilterWithoutAValueIsLeftOut() {
    assertThat(ListAddress.of("/list").with("q", null)).hasToString("/list");
    assertThat(ListAddress.of("/list").with("q", null).with("mine", true).with("kind", null))
        .hasToString("/list?mine=true");
  }

  @Test
  void aNameGivenTwiceStandsTwice() {
    assertThat(ListAddress.of("/list").with("status", "OPEN").with("status", "DONE"))
        .hasToString("/list?status=OPEN&status=DONE");
  }
}
