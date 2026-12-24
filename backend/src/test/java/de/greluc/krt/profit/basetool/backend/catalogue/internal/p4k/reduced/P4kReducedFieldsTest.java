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

import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** A path into a component row reads what lies there and refuses a value of another shape. */
class P4kReducedFieldsTest {

  @Test
  void anArrayWhereAnObjectIsExpected_cannotBeRead() {
    P4kReducedFields fields = fields("{\"limits\":[{\"x\":1}]}");

    assertThat(fields.number("limits", "x")).isNull();
    assertThat(unreadable(fields)).containsExactly("limits.x");
  }

  @Test
  void anObjectWhereAnArrayIsExpected_cannotBeRead() {
    P4kReducedFields fields = fields("{\"pools\":{\"0\":{\"size\":3}}}");

    assertThat(fields.integer(P4kFieldPath.of("pools").at(0).then("size"))).isNull();
    assertThat(unreadable(fields)).containsExactly("pools.0");
  }

  @ParameterizedTest
  @ValueSource(ints = {-1, 1, Integer.MAX_VALUE})
  void aPlaceOutsideAnArray_cannotBeRead(int place) {
    P4kReducedFields fields = fields("{\"pools\":[{\"size\":3}]}");

    assertThat(fields.integer(P4kFieldPath.of("pools").at(place).then("size"))).isNull();
    assertThat(unreadable(fields)).containsExactly("pools." + place);
  }

  @Test
  void aPlaceInAnArray_isRead() {
    P4kReducedFields fields = fields("{\"pools\":[{\"size\":3},{\"size\":4}]}");

    assertThat(fields.integer(P4kFieldPath.of("pools").at(1).then("size"))).isEqualTo(4);
    assertThat(unreadable(fields)).isEmpty();
  }

  @NotNull
  private static P4kReducedFields fields(@NotNull String json) {
    return new P4kReducedFields(JsonMapper.shared().readTree(json));
  }

  @NotNull
  private static Set<String> unreadable(@NotNull P4kReducedFields fields) {
    return fields.reading(null).unreadable();
  }
}
