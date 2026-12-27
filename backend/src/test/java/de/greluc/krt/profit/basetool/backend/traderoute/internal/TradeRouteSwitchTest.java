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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The route tool is off until its setting holds {@code true} (REQ-TRADE-167). */
class TradeRouteSwitchTest {

  private final SystemSettings settings = mock(SystemSettings.class);
  private final TradeRouteSwitch tool = new TradeRouteSwitch(settings);

  @Test
  void aFreshDatabaseStartsWithTheToolOff() {
    when(settings.getSettingValue("traderoutes.enabled")).thenReturn(Optional.empty());

    assertThat(tool.isEnabled()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({"true,true", "' true ',true", "false,false", "yes,false", "'',false"})
  void onlyTrueSwitchesTheToolOn(String stored, boolean enabled) {
    when(settings.getSettingValue("traderoutes.enabled")).thenReturn(Optional.of(stored));

    assertThat(tool.isEnabled()).isEqualTo(enabled);
  }
}
