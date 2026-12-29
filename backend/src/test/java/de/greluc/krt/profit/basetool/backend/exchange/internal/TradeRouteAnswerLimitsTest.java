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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeAlternativeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteReplanDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeStepStopDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** What the route tool stores and computes always fits the published schemas (REQ-TXCH-012). */
class TradeRouteAnswerLimitsTest {

  private static final String REQUEST = "trade-route-request.schema.json";
  private static final String STEP = "trade-route-step.schema.json";
  private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
  private static final Validator VALIDATOR = FACTORY.getValidator();
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @AfterAll
  static void closeTheValidator() {
    FACTORY.close();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '\'',
      textBlock =
          """
          /properties/maxStops                   | ,"maxStops":%d
          /properties/timeLimitMinutes           | ,"objective":"MAX_PROFIT","timeLimitMinutes":%d
          /properties/minimumProfit              | ,"objective":"FASTEST","minimumProfit":%d
          /properties/plannedRuns                | ,"plannedRuns":%d
          /$defs/ship/properties/reservedScu     | "reservedScu":%d
          /$defs/ship/properties/startingCapital | "startingCapital":%d
          """)
  void theRouteToolTakesWhatTheSchemaShowsAndNothingBeyond(String property, String member) {
    long most = ExchangePublishedSchemas.document(REQUEST).at(property + "/maximum").asLong();

    assertThat(VALIDATOR.validate(request(member.formatted(most)))).isEmpty();
    assertThat(VALIDATOR.validate(request(member.formatted(most + 1)))).isNotEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"replan", "optimise", "candidates", "alternatives"})
  void aStepTakesAsManyStopsAsItsSchema(String step) {
    int most =
        ExchangePublishedSchemas.document(STEP)
            .at("/$defs/%s/properties/stops/maxItems".formatted(step))
            .asInt();

    assertThat(VALIDATOR.validate(stepWith(most))).isEmpty();
    assertThat(VALIDATOR.validate(stepWith(most + 1))).isNotEmpty();
  }

  @Test
  void moreAlternativesThanTheSchemaHoldsLeaveOutTheOnesThatAddLeast() {
    int most =
        ExchangePublishedSchemas.document("trade-route-job.schema.json")
            .at("/$defs/result/properties/alternatives/oneOf/0/maxItems")
            .asInt();
    TradeRouteNames names = mock(TradeRouteNames.class);
    ExchangeTradeNamedDto named = new ExchangeTradeNamedDto(new UUID(1, 1), null, "Named");
    when(names.commodity(any(), any())).thenReturn(named);
    when(names.terminal(any(), any())).thenReturn(named);
    List<TradeRouteAlternative> bestFirst =
        LongStream.rangeClosed(0, most)
            .mapToObj(place -> alternativeThatAdds(most + 1 - place))
            .toList();

    assertThat(new TradeRouteChoiceMapper(names).alternatives(bestFirst))
        .extracting(ExchangeTradeAlternativeDto::profit)
        .containsExactlyElementsOf(
            LongStream.range(0, most).mapToObj(place -> most + 1 - place).toList());
  }

  @NotNull
  private static TradeRouteAlternative alternativeThatAdds(long profit) {
    return new TradeRouteAlternative(
        new UUID(1, 1),
        "Ore",
        0,
        1,
        new UUID(2, 1),
        "Shop",
        1,
        BigDecimal.ONE,
        BigDecimal.TEN,
        BigDecimal.ONE,
        BigDecimal.TEN,
        BigDecimal.valueOf(profit),
        BigDecimal.ZERO);
  }

  @NotNull
  private static RouteRequest request(@NotNull String member) {
    boolean ofTheShip = !member.startsWith(",");
    return MAPPER.readValue(
        "{\"ships\":[{\"shipTypeId\":\"%s\"%s}]%s}"
            .formatted(new UUID(1, 1), ofTheShip ? "," + member : "", ofTheShip ? "" : member),
        RouteRequest.class);
  }

  @NotNull
  private static ExchangeTradeRouteStepDto stepWith(int stops) {
    List<ExchangeTradeStepStopDto> sequence =
        Collections.nCopies(
            stops, new ExchangeTradeStepStopDto(ExchangeTradeRefDto.of(new UUID(3, 1)), null));
    return new ExchangeTradeRouteReplanDto(null, null, sequence, null, null, null, null);
  }
}
