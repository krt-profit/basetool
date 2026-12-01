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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import org.jetbrains.annotations.NotNull;

/**
 * Picks the error toast a hangar form fallback flashes for a backend refusal: the busy refusal of a
 * catalogue update holding the member's loaners (REQ-HANGAR-036) shows its own message, as the AJAX
 * path does; every other refusal shows the form's own failure message.
 */
final class HangarFailureToasts {

  /** The message of {@link BackendServiceException#CODE_HANGAR_LOANERS_BUSY}. */
  private static final String LOANERS_BUSY_KEY = "error.hangar.loanersBusy";

  private HangarFailureToasts() {}

  /**
   * Returns the message key of the error toast for a refused hangar write.
   *
   * @param e the backend refusal
   * @param fallbackKey the form's own failure message key
   * @return {@code error.hangar.loanersBusy} for a busy refusal, otherwise {@code fallbackKey}
   */
  static @NotNull String keyFor(@NotNull BackendServiceException e, @NotNull String fallbackKey) {
    return BackendServiceException.CODE_HANGAR_LOANERS_BUSY.equals(e.getProblemCode())
        ? LOANERS_BUSY_KEY
        : fallbackKey;
  }
}
