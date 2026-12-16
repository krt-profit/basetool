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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The catalogue's texts are found by key without regard to case, the first of a key counting. */
class P4kGameTextsTest {

  private static final P4kLocalisedText SLOT =
      new P4kLocalisedText("@itemport_Slot", "Slot", "Platz", P4kValueOrigin.UNENCRYPTED);

  @Test
  void aTextIsFoundByItsKeyInAnyCase() {
    P4kGameTexts texts = P4kGameTexts.of(List.of(SLOT));

    assertThat(texts.byKey("@itemport_slot")).isEqualTo(SLOT);
    assertThat(texts.byKey("@ITEMPORT_SLOT")).isEqualTo(SLOT);
  }

  @Test
  void theFirstTextOfAKeyCounts_andATextWithoutKeyIsLeftOut() {
    P4kLocalisedText later =
        new P4kLocalisedText("@itemport_slot", "Other", null, P4kValueOrigin.ENCRYPTED);
    P4kLocalisedText keyless =
        new P4kLocalisedText(null, "Loose", null, P4kValueOrigin.UNENCRYPTED);

    P4kGameTexts texts = P4kGameTexts.of(List.of(SLOT, later, keyless));

    assertThat(texts.byKey("@itemport_slot")).isEqualTo(SLOT);
  }

  @Test
  void anUnknownOrAbsentKeyFindsNothing() {
    assertThat(P4kGameTexts.of(List.of(SLOT)).byKey("@other")).isNull();
    assertThat(P4kGameTexts.of(List.of(SLOT)).byKey(null)).isNull();
    assertThat(P4kGameTexts.EMPTY.byKey("@itemport_slot")).isNull();
  }

  @Test
  void theTextsOfTheSameCatalogue_areEqual_soTwoReadsOfOneFileCompareAlike() {
    P4kLocalisedText other =
        new P4kLocalisedText("@itemport_other", "Other", null, P4kValueOrigin.UNENCRYPTED);

    assertThat(P4kGameTexts.of(List.of(SLOT, other)))
        .isEqualTo(P4kGameTexts.of(List.of(SLOT, other)))
        .hasSameHashCodeAs(P4kGameTexts.of(List.of(SLOT, other)))
        .isNotEqualTo(P4kGameTexts.of(List.of(SLOT)));
    assertThat(P4kGameTexts.of(List.of())).isEqualTo(P4kGameTexts.EMPTY);
  }
}
