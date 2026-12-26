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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** A text row gives a text only when each of its parts can be read (REQ-P4K-003). */
class P4kReducedTextsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String ID = "name:1:key";

  private final P4kReducedTexts texts = new P4kReducedTexts();

  @Test
  void aRow_givesItsTexts_andALanguageItLeavesOutGivesNone() {
    accept(text("@krt"), object("en", object("displayText", text("Krt"))));

    assertThat(resolved())
        .isEqualTo(new P4kLocalisedText("@krt", "Krt", null, P4kValueOrigin.UNENCRYPTED));
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "[]", P4kCells.UNREADABLE})
  void aPartOfAnotherForm_leavesNoText(@NotNull String part) {
    accept(text("@krt"), object("en", object("displayText", text("Krt")), "de", part));

    assertThat(P4kLocalisedText.isUnreadable(resolved())).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "[]", P4kCells.UNREADABLE})
  void translationsOfAnotherForm_leaveNoText(@NotNull String translations) {
    accept(text("@krt"), translations);

    assertThat(P4kLocalisedText.isUnreadable(resolved())).isTrue();
  }

  private void accept(@NotNull String key, @NotNull String translations) {
    texts.accept(MAPPER.readTree(object("id", text(ID), "key", key, "translations", translations)));
  }

  private P4kLocalisedText resolved() {
    return texts.resolve(new P4kSourced<>(ID, P4kValueOrigin.UNENCRYPTED));
  }
}
