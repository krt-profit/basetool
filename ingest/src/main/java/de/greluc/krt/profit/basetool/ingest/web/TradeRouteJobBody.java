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

package de.greluc.krt.profit.basetool.ingest.web;

import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import de.greluc.krt.profit.basetool.technical.DecimalLimits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonPointer;
import tools.jackson.core.util.JsonParserDelegate;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * A route job's input with an exact decimal margin for schema validation (REQ-TXCH-012,
 * REQ-TXCH-015).
 *
 * @param tree the client's document
 * @param violation a margin outside the inbound decimal limits, or {@code null}
 */
record TradeRouteJobBody(@NotNull JsonNode tree, @Nullable ExchangeSchemas.Violation violation) {

  private static final JsonPointer MARGIN = JsonPointer.compile("/safetyMarginPercent");
  private static final JsonPointer STEP_MARGIN = JsonPointer.compile("/request").append(MARGIN);

  /**
   * A search carries its margin at the root.
   *
   * @param input the search document and its scale check
   */
  @JsonDeserialize(using = SearchReader.class)
  record Search(@NotNull TradeRouteJobBody input) {}

  /**
   * An edit step can replace the request including its margin.
   *
   * @param input the edit document and the replacement request's scale check
   */
  @JsonDeserialize(using = StepReader.class)
  record Step(@NotNull TradeRouteJobBody input) {}

  /** Keeps the top-level margin exact without interpreting an extension named request. */
  static final class SearchReader extends ValueDeserializer<Search> {
    /**
     * Reads a search with exact precision at {@code /safetyMarginPercent}.
     *
     * @param parser the incoming JSON token stream
     * @param context the gateway's tree binding
     * @return the search and any decimal scale violation
     * @throws tools.jackson.core.JacksonException if the document cannot be read
     */
    @Override
    public @NotNull Search deserialize(
        @NotNull JsonParser parser, @NotNull DeserializationContext context) {
      return new Search(read(parser, context, MARGIN));
    }
  }

  /** Uses exact decimal binding inside the replacement request only. */
  static final class StepReader extends ValueDeserializer<Step> {
    /**
     * Reads a step with exact precision at {@code /request/safetyMarginPercent}.
     *
     * @param parser the incoming JSON token stream
     * @param context the gateway's tree binding
     * @return the step and any decimal scale violation
     * @throws tools.jackson.core.JacksonException if the document cannot be read
     */
    @Override
    public @NotNull Step deserialize(
        @NotNull JsonParser parser, @NotNull DeserializationContext context) {
      return new Step(read(parser, context, STEP_MARGIN));
    }
  }

  private static @NotNull TradeRouteJobBody read(
      @NotNull JsonParser parser,
      @NotNull DeserializationContext context,
      @NotNull JsonPointer target) {
    MarginParser margins = new MarginParser(parser, target);
    JsonNode tree = context.readTree(margins);
    return new TradeRouteJobBody(tree, margins.violation);
  }

  /** Preserves fractions that a double would round to a whole percentage. */
  private static final class MarginParser extends JsonParserDelegate {
    private static final int MAX_MARGIN_DEPTH = 2;

    private final @NotNull JsonPointer target;
    private @Nullable ExchangeSchemas.Violation violation;

    private MarginParser(@NotNull JsonParser parser, @NotNull JsonPointer target) {
      super(parser);
      this.target = target;
    }

    /**
     * Requests decimal binding for the selected margin and records an excessive scale.
     *
     * @return decimal for a bounded margin, otherwise the parser's number type
     * @throws tools.jackson.core.JacksonException if the numeric token cannot be read
     */
    @Override
    public NumberTypeFP getNumberTypeFP() {
      if (!MARGIN.matchesProperty(currentName())
          || streamReadContext().getNestingDepth() > MAX_MARGIN_DEPTH
          || !target.equals(streamReadContext().pathAsPointer())) {
        return super.getNumberTypeFP();
      }
      if (DecimalLimits.isWithinScale(getDecimalValue())) {
        return NumberTypeFP.BIG_DECIMAL;
      }
      violation =
          new ExchangeSchemas.Violation(target.toString(), "exceeds the decimal scale limit");
      return super.getNumberTypeFP();
    }
  }
}
