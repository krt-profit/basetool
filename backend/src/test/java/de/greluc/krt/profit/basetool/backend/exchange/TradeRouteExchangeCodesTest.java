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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.testsupport.exchange.ExchangeSeam;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** The refusal codes of the trade-route family (REQ-TXCH-021). */
class TradeRouteExchangeCodesTest {

  private static final String FAMILY = "TRADE_ROUTE";
  private static final String GATEWAY_CODE = "TRADE_ROUTE_DAILY_CAP";

  /** Refusals no route of the family can raise. */
  private static final Set<TradeRouteProblemCode> WEB_ONLY =
      EnumSet.of(
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_START_USED,
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED,
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CARGO_ABOARD,
          TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_NOT_PLANNABLE,
          TradeRouteProblemCode.TRADE_ROUTE_UNIT_LIMIT_REACHED,
          TradeRouteProblemCode.TRADE_ROUTE_MISSION_LIMIT_REACHED,
          TradeRouteProblemCode.TRADE_ROUTE_FLEET_UNIT_WITHOUT_SHIP,
          TradeRouteProblemCode.TRADE_ROUTE_FLEET_CHANGED);

  private static final Path ERRORS = Path.of("../docs/exchange/errors.md");
  private static final Pattern REGISTERED =
      Pattern.compile("^\\| `(TRADE_ROUTE[A-Z_]*)` \\| (\\d{3}) \\|", Pattern.MULTILINE);

  @Test
  void theGatewayPassesExactlyTheCodesTheFamilyRaises() {
    Set<String> passed =
        Stream.concat(
                ExchangeSeam.PASSED_THROUGH_CODES.stream(),
                ExchangeSeam.GATE_STATUSES.keySet().stream())
            .filter(code -> code.startsWith(FAMILY))
            .collect(Collectors.toCollection(TreeSet::new));

    assertThat(passed).isEqualTo(raised());
  }

  @Test
  void everyCodeIsRegisteredWithItsStatus() throws IOException {
    Set<String> registered =
        REGISTERED
            .matcher(Files.readString(ERRORS))
            .results()
            .map(TradeRouteExchangeCodesTest::entry)
            .collect(Collectors.toCollection(TreeSet::new));

    Set<String> expected =
        Arrays.stream(TradeRouteProblemCode.values())
            .filter(code -> !WEB_ONLY.contains(code))
            .map(code -> code.code() + " " + code.status().value())
            .collect(Collectors.toCollection(TreeSet::new));
    Stream.of(
            ExchangeProblemException.tradeRouteNotFound(),
            ExchangeProblemException.tradeRouteShareNotFound())
        .forEach(refusal -> expected.add(refusal.code() + " " + refusal.status().value()));
    expected.add(GATEWAY_CODE + " 429");
    assertThat(registered).isEqualTo(expected);
  }

  @NotNull
  private static String entry(@NotNull MatchResult row) {
    return row.group(1) + " " + row.group(2);
  }

  @NotNull
  private static Set<String> raised() {
    Set<String> codes =
        Arrays.stream(TradeRouteProblemCode.values())
            .filter(code -> !WEB_ONLY.contains(code))
            .map(TradeRouteProblemCode::code)
            .collect(Collectors.toCollection(TreeSet::new));
    codes.add(ExchangeProblemException.TRADE_ROUTE_NOT_FOUND);
    codes.add(ExchangeProblemException.TRADE_ROUTE_SHARE_NOT_FOUND);
    codes.add(GATEWAY_CODE);
    return codes;
  }
}
