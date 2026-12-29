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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Each resource's change set tells which of its ops take an entry away (REQ-XCH-021). */
class ExchangeOpSetTest {

  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  private static final String LOT =
      "'material':{'name':'Gold'},'location':{'name':'Area18'},'quality':0,'stolen':false,"
          + "'expectedQuantity':{'amount':5,'unit':'SCU'}";

  private static final String NOTES = "'loadoutId':'11111111-1111-1111-1111-111111111111',";

  /**
   * Removals count, and additions and changes do not.
   *
   * @param type the change set's type
   * @param ops the ops as a client sends them, with single quotes
   * @param removals how many of them take an entry away
   */
  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '~',
      value = {
        "ExchangeBlueprintChangeSet | {'op':'add','key':'a'},{'op':'remove','key':'b'} | 1",
        "ExchangeStockChangeSet"
            + "| {'op':'set-quantity','quantity':{'amount':0.0,'unit':'SCU'},LOT},"
            + "{'op':'set-quantity','quantity':{'amount':1,'unit':'SCU'},LOT},"
            + "{'op':'share','quantity':{'amount':0,'unit':'SCU'},LOT} | 1",
        "ExchangeStockChangeSet"
            + "| {'op':'set-quantity','quantity':{'amount':0.0004,'unit':'SCU'},LOT} | 1",
        "ExchangeStockChangeSet"
            + "| {'op':'set-quantity','quantity':{'amount':0.0005,'unit':'SCU'},LOT} | 0",
        "ExchangeShipChangeSet | {'op':'remove','shipId':'a'},{'op':'upsert'},{'op':'link'} | 1",
        "ExchangeLoanerChangeSet | {'op':'hide','loanerId':'a'},{'op':'show','loanerId':'b'} | 0",
        "ExchangeOrgStockChangeSet"
            + "| {'op':'book-out','unit':'11111111-1111-1111-1111-111111111111'} | 0",
        "ExchangeRefineryOrderChangeSet"
            + "| {'op':'delete','id':'a'},{'op':'cancel','id':'b'},{'op':'good-remove'} | 1",
        "ExchangeLoadoutChangeSet"
            + "| {'op':'delete','loadoutId':'a'},{'op':'update'},{'op':'delete'} | 2",
        "ExchangeLoadoutNotesChange | {'op':'delete'},{'op':'set','text':'x'} | 1"
      })
  void itsRemovalsAreCounted(String type, String ops, int removals) throws ClassNotFoundException {
    int size = ops.split("'op':", -1).length - 1;

    assertThat(read(type, ops).removed(result(size))).isEqualTo(removals);
  }

  @Test
  void aRemovalThatIsNotAppliedDoesNotCount() throws ClassNotFoundException {
    ExchangeOpSet<?> set =
        read("ExchangeShipChangeSet", "{'op':'remove'},{'op':'remove'},{'op':'remove'}");

    assertThat(set.removed(result(3, 1))).isEqualTo(2);
  }

  private static ExchangeOpSet<?> read(String type, String ops) throws ClassNotFoundException {
    String json =
        "{" + (type.endsWith("NotesChange") ? NOTES : "") + "'dryRun':true,'ops':[" + ops + "]}";
    Class<?> named = Class.forName(ExchangeOpSet.class.getPackageName() + "." + type);
    return (ExchangeOpSet<?>) MAPPER.readValue(json.replace("LOT", LOT).replace('\'', '"'), named);
  }

  private static ExchangeChangeResultDto result(int ops, int... unchanged) {
    List<ExchangeChangeResultDto.OpResult> results =
        Arrays.stream(unchanged)
            .mapToObj(index ->
                new ExchangeChangeResultDto.OpResult(
                    index, null, "unchanged", null, null, null, null))
            .toList();
    return new ExchangeChangeResultDto(
        true, ops - results.size(), results.size(), 0, results, null, null, null, null, null, null);
  }
}
