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

package de.greluc.krt.profit.basetool.frontend.template;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.template.CssRules.Rule;
import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Build-time check that the parts of a flight keep the side margins that centre them in one column
 * on a wide screen (REQ-TRADE-158).
 */
class FlightColumnTest {

  /** The stylesheet of the flight view. */
  private static final String SHEET = "static/css/pages/traderoute/flight.css";

  /**
   * Asserts that the column centres every part of the body.
   *
   * @throws IOException if the stylesheet cannot be read
   * @throws URISyntaxException if the classpath root cannot be resolved
   */
  @Test
  void theBodyCentresItsParts() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(SHEET), ".flight-body > *"))
        .anyMatch(body -> CssRules.declares(body, "margin-inline", "auto"));
  }

  /**
   * Asserts that a part of the body sets no margin that takes the centring away.
   *
   * @param part the class selector of the part
   * @throws IOException if the stylesheet cannot be read
   * @throws URISyntaxException if the classpath root cannot be resolved
   */
  @ParameterizedTest
  @ValueSource(strings = {".flight-conflict", ".flight-hint", ".flight-last", ".flight-card"})
  void noPartTakesTheCentringAway(String part) throws IOException, URISyntaxException {
    List<Rule> rules = CssRules.read(SHEET);
    assertThat(CssRules.declarations(rules, part))
        .isNotEmpty()
        .noneMatch(body -> CssRules.sets(body, "margin"))
        .noneMatch(body -> CssRules.sets(body, "margin-inline"));
  }
}
