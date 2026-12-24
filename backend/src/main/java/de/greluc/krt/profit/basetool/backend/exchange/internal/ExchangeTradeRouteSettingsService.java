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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteSettingsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteSettingsDto.ExchangeTradeStopMinutesDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopMinutesReader;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Answers the times a member's routes are computed with (REQ-TXCH-008). */
@Service
@RequiredArgsConstructor
public class ExchangeTradeRouteSettingsService {

  private final MemberStopMinutesReader minutes;

  /**
   * Reads the member's times.
   *
   * @param caller the acting member and client
   * @return the times, the defaults where the member set none
   */
  @NotNull
  public ExchangeTradeRouteSettingsDto settings(@NotNull ExchangeCaller caller) {
    MemberStopMinutes own = minutes.minutesOf(caller.member());
    return new ExchangeTradeRouteSettingsDto(
        own.version(), byKind(own.stopOverheads()), byKind(own.convoySurcharges()));
  }

  @NotNull
  private static ExchangeTradeStopMinutesDto byKind(@NotNull Map<LocationKind, Integer> minutes) {
    return new ExchangeTradeStopMinutesDto(
        Objects.requireNonNull(minutes.get(LocationKind.SPACE_STATION)),
        Objects.requireNonNull(minutes.get(LocationKind.CITY)),
        Objects.requireNonNull(minutes.get(LocationKind.OUTPOST)),
        Objects.requireNonNull(minutes.get(LocationKind.OTHER)));
  }
}
