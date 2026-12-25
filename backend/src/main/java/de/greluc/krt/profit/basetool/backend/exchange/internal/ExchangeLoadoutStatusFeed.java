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

import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Brings the loadouts of which the catalogue changed a status into the loadout feed again, in the
 * publisher's transaction and attributed to whoever runs it (REQ-LXCH-003).
 */
@Component
@RequiredArgsConstructor
public class ExchangeLoadoutStatusFeed {

  private final ExchangeChangeRepository changeRepository;

  /**
   * Announces the loadouts.
   *
   * @param change the loadouts whose status changed
   */
  @EventListener
  @Transactional(propagation = Propagation.MANDATORY)
  public void statusesChanged(@NotNull LoadoutStatusesChanged change) {
    changeRepository.announceLoadouts(UuidArrayLiteral.of(change.loadoutIds()));
  }
}
