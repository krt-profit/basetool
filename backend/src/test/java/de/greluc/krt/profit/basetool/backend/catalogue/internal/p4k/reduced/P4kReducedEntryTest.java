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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A list is only read when every value of every entry can be used (REQ-P4K-003). */
class P4kReducedEntryTest {

  private static final JsonMapper MAPPER =
      JsonMapper.builder().enable(JsonReadFeature.ALLOW_SINGLE_QUOTES).build();

  /** One reward. */
  private record Reward(String currency, Long amount, Double chance, Boolean bonus) {}

  @Test
  void aWholeList_isReadInItsOrder() {
    assertThat(rewards("[" + reward("'aUEC'", "7", "0.5", "true") + "]").value())
        .containsExactly(new Reward("aUEC", 7L, 0.5, true));
  }

  @Test
  void aValueTheSourceLeavesOut_isUsable() {
    assertThat(rewards("[" + reward("'aUEC'", "null", "0.5", "true") + "]").value())
        .containsExactly(new Reward("aUEC", null, 0.5, true));
  }

  @ParameterizedTest
  @ValueSource(strings = {"'many'", "true", "1.5", "9223372036854775808", "{'unit':'SCU'}"})
  void aNumberThatIsNone_makesTheListUnreadable(String amount) {
    assertThat(rewards("[" + reward("'aUEC'", amount, "0.5", "true") + "]").gap())
        .isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void aTextABooleanOrAChanceThatIsNone_makesTheListUnreadable() {
    assertThat(
            List.of(
                reward("5", "7", "0.5", "true"),
                reward("'aUEC'", "7", "'NaN'", "true"),
                reward("'aUEC'", "7", "0.5", "'yes'")))
        .allSatisfy(
            entry -> assertThat(rewards("[" + entry + "]").gap()).isEqualTo(P4kGap.UNREADABLE));
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "null", "'aUEC'", "[]"})
  void anEntryThatIsNoObject_makesTheListUnreadable(String entry) {
    String good = reward("'aUEC'", "7", "0.5", "true");

    assertThat(rewards("[" + good + "," + entry + "]").gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void anEntryThatLacksAField_makesTheListUnknown() {
    assertThat(rewards("[{'currency':'aUEC','amount':7,'chance':0.5}]").gap())
        .isEqualTo(P4kGap.UNKNOWN);
  }

  @Test
  void theFieldsAnObjectLacks_areNamedUntilAValueCannotBeRead() {
    P4kReducedEntry row = P4kReducedEntry.of(json("{'link':7,'size':null}"));

    row.text("name");
    assertThat(row.unusable()).containsExactly("name");
    row.link("link");
    assertThat(row.unusable()).containsExactly("link");
    assertThat(row.lacks("name")).isTrue();
    assertThat(row.lacks("size")).isFalse();
  }

  @Test
  void aNestedValue_isReportedByItsPath() {
    P4kReducedEntry row =
        P4kReducedEntry.of(json("{'ports':[{'size':'big','ports':[{'size':1},{'size':[]}]}]}"));
    row.list("ports", P4kReducedEntryTest::sizes);

    assertThat(row.unusable()).containsExactly("ports.ports.size", "ports.size");
    assertThat(row.gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void anObjectTheSourceLeavesOut_hasNoFields_andOneThatIsNoneCannotBeUsed() {
    P4kReducedEntry none = P4kReducedEntry.of(json("{'link':null}"));
    P4kReducedEntry broken = P4kReducedEntry.of(json("{'link':7}"));

    assertThat(none.in("link").text("guid")).isNull();
    assertThat(none.gap()).isNull();
    assertThat(broken.in("link").text("guid")).isNull();
    assertThat(broken.unusable()).containsExactly("link");
  }

  private static Integer sizes(P4kReducedEntry port) {
    if (P4kReducedCells.child(port.cell(), "ports").isArray()) {
      port.list("ports", P4kReducedEntryTest::sizes);
    }
    return port.integer("size");
  }

  private static P4kSourced<List<Reward>> rewards(String list) {
    return P4kReducedEntry.readList(
        json(list),
        entry ->
            new Reward(
                entry.text("currency"),
                entry.whole("amount"),
                entry.number("chance"),
                entry.bool("bonus")));
  }

  private static String reward(String currency, String amount, String chance, String bonus) {
    return "{'currency':%s,'amount':%s,'chance':%s,'bonus':%s}"
        .formatted(currency, amount, chance, bonus);
  }

  private static JsonNode json(String json) {
    return MAPPER.readTree(json);
  }
}
