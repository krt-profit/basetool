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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoLoadingFacts;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The loading values from the game's record or the configured defaults (REQ-TRADE-016). */
class CatalogueLoadingRulesTest {

  private static final Map<Integer, Double> DEFAULT_SECONDS =
      Map.of(1, 2.0, 2, 3.0, 4, 5.0, 8, 8.0, 16, 12.0, 24, 15.0, 32, 18.0);

  private final CatalogueLoadingRules rules =
      new CatalogueLoadingRules(BoundProperties.defaults(TradeRouteProperties.class));

  @Test
  void theRecordsValuesAreTakenWithoutTheBoxesBelowOneScu() {
    LoadingRules read =
        rules.from(
            new CargoLoadingFacts(
                100.0,
                80.0,
                List.of(new CargoBoxValue(0.125, 0), new CargoBoxValue(8, 7)),
                List.of(new CargoBoxValue(8, 6)),
                140.0,
                List.of(new CargoBoxValue(8, 170))));

    assertThat(read.loading()).isEqualTo(new BoxRate(100, Map.of(8, 7.0)));
    assertThat(read.unloading()).isEqualTo(new BoxRate(80, Map.of(8, 6.0)));
    assertThat(read.fee()).isEqualTo(new BoxRate(140, Map.of(8, 170.0)));
    assertThat(read.defaults()).isFalse();
    assertThat(read.elevatorSecondsPerBox()).isEqualTo(20);
    assertThat(read.dockSecondsPerTransfer()).isEqualTo(300);
  }

  @Test
  void missingTimesTakeTheDefaultsAndAreMarked() {
    LoadingRules read = rules.from(new CargoLoadingFacts(100.0, null, null, List.of(), null, null));

    assertThat(read.loading()).isEqualTo(new BoxRate(120, DEFAULT_SECONDS));
    assertThat(read.unloading()).isEqualTo(new BoxRate(120, DEFAULT_SECONDS));
    assertThat(read.fee())
        .isEqualTo(
            new BoxRate(
                150,
                Map.of(1, 30.0, 2, 55.0, 4, 100.0, 8, 190.0, 16, 360.0, 24, 495.0, 32, 680.0)));
    assertThat(read.defaults()).isTrue();
  }
}
