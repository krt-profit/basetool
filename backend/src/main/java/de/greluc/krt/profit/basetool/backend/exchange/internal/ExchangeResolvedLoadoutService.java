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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutView;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One of the member's loadouts, resolved as the editor resolves it (REQ-LXCH-004). */
@Service
@RequiredArgsConstructor
public class ExchangeResolvedLoadoutService {

  private final ResolvedLoadoutReader resolved;
  private final ShipRepository ships;
  private final ExchangeHangarMetrics metrics;

  /**
   * Resolves a loadout and counts it as a read of the client.
   *
   * @param caller the client and member
   * @param loadoutId the loadout
   * @return the loadout with the part that counts on every slot
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   * @throws ExchangeProblemException {@code 409 LOADOUT_DORMANT} while its ship's type carries none
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeResolvedLoadoutDto read(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    ResolvedLoadoutView loadout =
        Entities.require(
            resolved.read(caller.member(), loadoutId), "The loadout is unknown to the member.");
    if (loadout.dormant()) {
      throw ExchangeProblemException.loadoutDormant();
    }
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOADOUT_RESOLVED);
    return answer(loadout, !ships.findLoanerIdsAmong(List.of(loadout.shipId())).isEmpty());
  }

  private static @NotNull ExchangeResolvedLoadoutDto answer(
      @NotNull ResolvedLoadoutView loadout, boolean onLoaner) {
    String ship = loadout.shipId().toString();
    return new ExchangeResolvedLoadoutDto(
        loadout.id().toString(),
        onLoaner ? null : ship,
        onLoaner ? ship : null,
        loadout.counters().label(),
        loadout.counters().equipment(),
        loadout.counters().activeMark(),
        ExchangeResolvedSlots.paint(loadout.paint()),
        ExchangeResolvedSlots.of(loadout.slots()),
        ExchangeResolvedSlots.weaponGroups(loadout.slots()));
  }
}
