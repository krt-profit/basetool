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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexValues.CrewRange;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link UexValues#parseCrew(String)} over the crew-string shapes of the UEX {@code
 * /vehicles} payload and malformed input (REQ-DATA-015, ADR-0148), and for {@link
 * UexValues#parseIdList(String)} over the {@code ids_*} lists of {@code /commodities}
 * (REQ-DATA-031).
 */
class UexValuesTest {

  @Test
  @DisplayName("a single number means an exact crew, so both bounds are filled")
  void singleValue_fillsBothBounds() {
    assertEquals(new CrewRange(1, 1), UexValues.parseCrew("1"));
    assertEquals(new CrewRange(8, 8), UexValues.parseCrew("8"));
  }

  @Test
  @DisplayName("a comma pair is a min/max range")
  void pair_isSplitIntoMinAndMax() {
    assertEquals(new CrewRange(1, 2), UexValues.parseCrew("1,2"));
    assertEquals(new CrewRange(1, 1), UexValues.parseCrew("1,1"));
    assertEquals(new CrewRange(4, 8), UexValues.parseCrew(" 4 , 8 "));
  }

  @Test
  @DisplayName("a reversed pair never yields a max below its min")
  void reversedPair_isNormalised() {
    assertEquals(new CrewRange(3, 3), UexValues.parseCrew("3,1"));
  }

  @Test
  @DisplayName("absent, blank and unparseable crews leave BOTH bounds null")
  void unparseable_yieldsNoBounds() {
    for (String raw : new String[] {null, "", "   ", "x", "1,x", "1,", ","}) {
      CrewRange range = UexValues.parseCrew(raw);
      assertNull(range.min(), "min for '" + raw + "'");
      assertNull(range.max(), "max for '" + raw + "'");
    }
  }

  @Test
  @DisplayName("bounds past the second are ignored rather than failing the whole value")
  void extraBounds_areIgnored() {
    assertEquals(new CrewRange(2, 5), UexValues.parseCrew("2,5,9"));
  }

  @Test
  @DisplayName("an id list keeps its order and drops repeats")
  void idList_keepsOrderWithoutRepeats() {
    assertEquals(List.of(18, 25, 73, 75), List.copyOf(UexValues.parseIdList("18,25,73,75")));
    assertEquals(List.of(4, 2), List.copyOf(UexValues.parseIdList(" 4 , 2 ,4")));
  }

  @Test
  @DisplayName("blank and non-numeric id entries are skipped, an absent list is empty")
  void idList_skipsUnparseableEntries() {
    assertEquals(Set.of(7), UexValues.parseIdList("7,,x, "));
    for (String raw : new String[] {null, "", "  ", ","}) {
      assertTrue(UexValues.parseIdList(raw).isEmpty(), "ids for '" + raw + "'");
    }
  }

  @Test
  void gameVersion_isTrimmedAndNoneWhenBlankOrTooLong() {
    assertEquals("4.10.3", UexValues.parseGameVersion(" 4.10.3 "));
    assertNull(UexValues.parseGameVersion(null));
    assertNull(UexValues.parseGameVersion(" "));
    assertNull(UexValues.parseGameVersion("5".repeat(33)));
  }

  @Test
  @DisplayName("a container list is split into its sizes in UEX order")
  void containerSizes_areParsedInOrder() {
    assertEquals(
        List.of(1, 2, 4, 8, 16, 24, 32), UexValues.parseContainerSizes("1,2,4,8,16,24,32"));
    assertEquals(List.of(8, 16), UexValues.parseContainerSizes(" 8, 16 "));
  }

  @Test
  @DisplayName("absent, blank and unparseable container lists are dropped whole")
  void containerSizes_unparseable_yieldNull() {
    for (String raw : new String[] {null, "", "   ", "x", "1,x", "1,", ","}) {
      assertNull(UexValues.parseContainerSizes(raw), "sizes for '" + raw + "'");
    }
  }

  @Test
  @DisplayName("a size of zero or below is unknown, as an absent one is")
  void size_withoutAnyExtent_yieldsNull() {
    for (Integer raw : new Integer[] {null, 0, -1}) {
      assertNull(UexValues.asSizeOrNull(raw), "size for " + raw);
    }
    assertEquals(1, UexValues.asSizeOrNull(1));
  }

  @Test
  @DisplayName("every inventory grade from not traded to full stock is kept")
  void inventoryGrade_keepsTheUexScale() {
    for (int grade = 0; grade <= 7; grade++) {
      assertEquals(grade, UexValues.parseInventoryGrade(grade));
    }
  }

  @Test
  @DisplayName("an absent grade and one outside the UEX scale stay unknown")
  void inventoryGrade_outsideTheScale_yieldsNull() {
    for (Integer raw : new Integer[] {null, -1, 8, Integer.MAX_VALUE}) {
      assertNull(UexValues.parseInventoryGrade(raw), "grade for " + raw);
    }
  }
}
