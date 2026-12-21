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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

/** The unit an item fact's value is expressed in (REQ-P4K-111). */
public enum GameItemFactUnit {
  /** A plain number without a unit, e.g. a damage threshold or a thermal energy draw. */
  NONE,
  /** A fraction of one as the game states it, e.g. a shield's resistance. */
  FRACTION,
  /** A fraction of one shown as a percentage, e.g. an armour's damage mitigation. */
  PERCENT,
  /** A ratio of two quantities of the same kind, e.g. a reserve pool's health ratio. */
  RATIO,
  /** Seconds. */
  SECOND,
  /** Metres. */
  METER,
  /** Metres per second. */
  METER_PER_SECOND,
  /** Metres per second squared. */
  METER_PER_SECOND_SQUARED,
  /** Degrees of angle. */
  DEGREE,
  /** Health points per second. */
  HEALTH_PER_SECOND,
  /** A factor a quantity is multiplied by, e.g. an armour's signal or damage multiplier. */
  MULTIPLIER,
  /** Power segments, the whole units of power a component draws or a power range starts at. */
  POWER_SEGMENT,
  /** Standard resource units per second. */
  SRU_PER_SECOND,
  /** Hundredths of a standard resource unit per second. */
  CENTI_SRU_PER_SECOND,
  /** Millionths of a standard resource unit per second. */
  MICRO_SRU_PER_SECOND
}
