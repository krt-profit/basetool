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

import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.time.Duration;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs the bounded locks of a service under unit test at once, without a database. */
public class GrantedLocks extends LockWaitBound {

  /** Creates the double; it never reads or sets a {@code lock_timeout}. */
  public GrantedLocks() {
    super(mock(JdbcTemplate.class));
  }

  @Override
  public void within(@NotNull Duration bound, @NotNull Runnable... locks) {
    for (Runnable lock : locks) {
      lock.run();
    }
  }

  @Override
  public <T> T reading(@NotNull Duration bound, @NotNull Supplier<T> lock) {
    return lock.get();
  }

  @Override
  public <T> T readingSinceStart(@NotNull Duration bound, @NotNull Supplier<T> lock) {
    return lock.get();
  }
}
