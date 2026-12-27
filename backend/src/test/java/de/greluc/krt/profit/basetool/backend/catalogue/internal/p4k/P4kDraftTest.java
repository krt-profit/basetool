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
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What a correction leaves open in a list that is only usable as a whole (REQ-P4K-092). */
class P4kDraftTest {

  private static final P4kDraft<List<String>> DRAFT =
      new P4kDraft<>(
          List.of("a", "b"),
          P4kValueOrigin.UNENCRYPTED,
          Set.of("[1].amount", "[1].amountDe", "[2].scope.guid", "[12]"));

  @Test
  void aFilledPlace_takesWhatLiesBelowIt_andNoPlaceThatOnlyStartsAlike() {
    assertThat(DRAFT.holesWithout("[1].amount"))
        .containsExactlyInAnyOrder("[1].amountDe", "[2].scope.guid", "[12]");
    assertThat(DRAFT.holesWithout("[2]")).doesNotContain("[2].scope.guid").contains("[12]");
    assertThat(DRAFT.holesWithout("")).isEmpty();
  }

  @Test
  void aRemovedEntry_movesTheLaterOnesUp() {
    assertThat(DRAFT.holesWithoutEntry("[1]")).containsExactlyInAnyOrder("[1].scope.guid", "[11]");
    assertThat(DRAFT.holesWithoutEntry("[5]"))
        .containsExactlyInAnyOrder("[1].amount", "[1].amountDe", "[2].scope.guid", "[11]");
  }

  @Test
  void theLastFilledHole_makesTheDraftTheValue() {
    P4kSourced<List<String>> open = P4kSourced.partly(DRAFT, P4kGap.UNREADABLE);
    P4kSourced<List<String>> filled =
        P4kSourced.partly(
            new P4kDraft<>(DRAFT.value(), DRAFT.origin(), Set.of()), P4kGap.UNREADABLE);

    assertThat(open.value()).isNull();
    assertThat(open.keepsStored()).isTrue();
    assertThat(open.readable()).isEqualTo(DRAFT.value());
    assertThat(filled).isEqualTo(new P4kSourced<>(DRAFT.value(), P4kValueOrigin.UNENCRYPTED));
  }
}
