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

/** Meter names, tag keys and label values owned by the hangar. */
public final class HangarMetricNames {

  /** Prevents instantiation of the meter name holder. */
  private HangarMetricNames() {}

  /**
   * Counter {@code basetool_loaner_changes_total{trigger,change}}: the loaners the reconciler added
   * or removed, by trigger, counted once the trigger committed (REQ-HANGAR-036, REQ-OBS-011).
   */
  public static final String LOANER_CHANGES = "basetool.loaner.changes";

  /**
   * Counter {@code basetool_loaner_repairs_total{change}}: the loaners the daily repair run added
   * or removed, counted once each member's repair committed (REQ-HANGAR-036).
   */
  public static final String LOANER_REPAIRS = "basetool.loaner.repairs";

  /**
   * Timer {@code basetool_loaner_grants_wait_seconds{outcome}}: how long a write that can change a
   * member's loaners waited for the shared loaner-grants lock and, when its sender waits for it,
   * for the member's loaner lock, {@link #GRANTS_WAIT_ACQUIRED} or {@link #GRANTS_WAIT_REFUSED}
   * once the bound ran out (REQ-HANGAR-036).
   */
  public static final String LOANER_GRANTS_WAIT = "basetool.loaner.grants.wait";

  /** The outcome label of a wait that got the locks. */
  public static final String GRANTS_WAIT_ACQUIRED = "acquired";

  /** The outcome label of a wait the bound ended, answered {@code HANGAR_LOANERS_BUSY}. */
  public static final String GRANTS_WAIT_REFUSED = "refused";

  /**
   * Counter {@code basetool_ship_lock_refusals_total}: the writes that lock ships without a loaner
   * lock and were answered {@code HANGAR_LOANERS_BUSY} because another transaction held a ship past
   * the bound (REQ-HANGAR-036). A refusal behind a loaner lock counts in {@link
   * #LOANER_GRANTS_WAIT} alone.
   */
  public static final String SHIP_LOCK_REFUSALS = "basetool.ship.lock.refusals";

  /** Tag key: the reconcile trigger in lower case, a bounded enumeration. */
  public static final String TAG_TRIGGER = "trigger";

  /** Tag key: {@link #LOANER_CHANGE_ADDED} or {@link #LOANER_CHANGE_REMOVED}. */
  public static final String TAG_CHANGE = "change";

  /** The change label of a loaner the member newly holds. */
  public static final String LOANER_CHANGE_ADDED = "added";

  /** The change label of a loaner the member stopped holding. */
  public static final String LOANER_CHANGE_REMOVED = "removed";
}
