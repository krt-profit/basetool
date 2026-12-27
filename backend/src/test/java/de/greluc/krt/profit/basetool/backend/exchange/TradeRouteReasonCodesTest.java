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

package de.greluc.krt.profit.basetool.backend.exchange;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The reasons of an estimated or unknown duration a client is told (REQ-TXCH-005). */
class TradeRouteReasonCodesTest {

  private static final Path RESOURCE = Path.of("../docs/exchange/resources/trade-routes.md");
  private static final Pattern REASONS =
      Pattern.compile("`reasons` holds the codes for either:(.*?)\\n- ", Pattern.DOTALL);
  private static final Pattern CODE = Pattern.compile("`([A-Z_]+)`");
  private static final String ESTIMATED_HOLD = "CARGO_GRID_CAPACITY";

  @Test
  void theDocumentationNamesExactlyTheReasonsAnAnswerCanCarry() throws IOException {
    String listed =
        REASONS
            .matcher(Files.readString(RESOURCE).replace("\r", ""))
            .results()
            .map(found -> found.group(1))
            .collect(Collectors.joining());
    Set<String> documented =
        CODE.matcher(listed)
            .results()
            .map(found -> found.group(1))
            .collect(Collectors.toCollection(TreeSet::new));

    Set<String> carried =
        Stream.of(
                TravelEstimate.values(),
                TravelGap.values(),
                StopEstimate.values(),
                DriveEstimate.values())
            .flatMap(Arrays::stream)
            .map(Enum::name)
            .collect(Collectors.toCollection(TreeSet::new));
    carried.add(ESTIMATED_HOLD);

    assertThat(documented).isEqualTo(carried);
  }
}
