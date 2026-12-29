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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Every refusal of the loadout module has its reason in the published registry (REQ-LXCH-011). */
class ExchangeLoadoutReasonsTest {

  /** The codes only a malformed op, or a route the exchange does not offer, can raise. */
  private static final Set<LoadoutProblemCode> MALFORMED =
      EnumSet.of(
          LoadoutProblemCode.LOADOUT_VERSION_MISSING,
          LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE,
          LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE,
          LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED,
          LoadoutProblemCode.LOADOUT_NOTE_HAS_SLOT);

  @Test
  void everyRefusal_hasRegisteredReason() throws IOException {
    String registry = Files.readString(Path.of("..", "docs", "exchange", "errors.md"));

    assertThat(EnumSet.complementOf(EnumSet.copyOf(MALFORMED)))
        .allSatisfy(
            code -> assertThat(registry).contains("| `" + ExchangeLoadoutReasons.of(code) + "` |"));
  }

  @Test
  void aMalformedOp_refusesTheWholeSet() {
    assertThat(MALFORMED)
        .allSatisfy(code ->
            assertThatThrownBy(() -> ExchangeLoadoutReasons.of(code))
                .isInstanceOf(BadRequestException.class));
  }
}
