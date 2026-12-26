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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * Bounds how long a write someone waits for in a browser waits for the ships it locks, so it is
 * refused while its sender still listens and cannot commit unseen (REQ-HANGAR-036). Every refusal
 * counts in {@code basetool_ship_lock_refusals_total}.
 */
@Component
public class ShipLockWait {

  private final LockWaitBound waitBound;
  private final Counter refusals;

  /**
   * Creates the bound and registers its counter at zero.
   *
   * @param waitBound the transaction-local bound
   * @param meterRegistry the registry
   */
  public ShipLockWait(@NotNull LockWaitBound waitBound, @NotNull MeterRegistry meterRegistry) {
    this.waitBound = waitBound;
    this.refusals =
        Counter.builder(HangarMetricNames.SHIP_LOCK_REFUSALS)
            .description("Writes refused because a ship they lock stayed locked (REQ-HANGAR-036)")
            .register(meterRegistry);
  }

  /**
   * Locks ships in the running transaction and waits for each at most {@link
   * LockWaitBound#MEMBER_WRITE}; the transaction's own {@code lock_timeout} holds again afterwards.
   *
   * @param lock the statement that locks the ships
   * @param <T> what the statement reads
   * @return what the statement read
   * @throws ShipsBusyException when another transaction held a ship past the bound; the transaction
   *     can only roll back
   */
  public <T> T bounded(@NotNull Supplier<T> lock) {
    try {
      return waitBound.reading(LockWaitBound.MEMBER_WRITE, lock);
    } catch (PessimisticLockingFailureException e) {
      refusals.increment();
      throw new ShipsBusyException(e);
    }
  }
}
