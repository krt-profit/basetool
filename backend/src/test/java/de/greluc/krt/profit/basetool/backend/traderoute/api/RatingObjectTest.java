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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Each scale rates by its own ids and no others (REQ-TRADE-115). */
class RatingObjectTest {

  private static final UUID PLACE = new UUID(0, 1);
  private static final UUID TERMINAL = new UUID(0, 2);
  private static final UUID COMMODITY = new UUID(0, 3);

  @Test
  void theIdsOfAScaleMakeItsObjectComplete() {
    assertThat(
            Stream.of(
                RatingObject.danger(PLACE),
                RatingObject.bugs(TERMINAL),
                RatingObject.availability(TERMINAL, COMMODITY, TradeSide.SALE)))
        .allMatch(RatingObject::isComplete);
  }

  @ParameterizedTest
  @MethodSource
  void anIdTooFewOrTooManyIsRefused(RatingObject object) {
    assertThat(object.isComplete()).isFalse();
  }

  private static Stream<RatingObject> anIdTooFewOrTooManyIsRefused() {
    return Stream.of(
        new RatingObject(RatingScale.DANGER, null, null, null, null),
        new RatingObject(RatingScale.DANGER, PLACE, TERMINAL, null, null),
        new RatingObject(RatingScale.DANGER, PLACE, null, COMMODITY, null),
        new RatingObject(RatingScale.DANGER, PLACE, null, null, TradeSide.SALE),
        new RatingObject(RatingScale.BUGS, null, null, null, null),
        new RatingObject(RatingScale.BUGS, PLACE, TERMINAL, null, null),
        new RatingObject(RatingScale.BUGS, null, TERMINAL, COMMODITY, null),
        new RatingObject(RatingScale.BUGS, null, TERMINAL, null, TradeSide.SALE),
        new RatingObject(RatingScale.AVAILABILITY, PLACE, TERMINAL, COMMODITY, TradeSide.SALE),
        new RatingObject(RatingScale.AVAILABILITY, null, null, COMMODITY, TradeSide.SALE),
        new RatingObject(RatingScale.AVAILABILITY, null, TERMINAL, null, TradeSide.SALE),
        new RatingObject(RatingScale.AVAILABILITY, null, TERMINAL, COMMODITY, null));
  }
}
