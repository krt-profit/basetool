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

package de.greluc.krt.profit.basetool.backend.support;

import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs the ship locks of a service under unit test at once, without a database. */
public class GrantedShipLocks extends ShipLockWait {

  /** Creates the double; its bound is never asked. */
  public GrantedShipLocks() {
    super(new LockWaitBound(mock(JdbcTemplate.class)), new SimpleMeterRegistry());
  }

  @Override
  public <T> T bounded(@NotNull Supplier<T> lock) {
    return lock.get();
  }
}
