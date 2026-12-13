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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

/** The p4kx source that last wrote a ship type's RSI identity (REQ-P4K-087). */
public enum RsiIdentitySource {

  /** The curated dataset of ships players cannot fly yet ({@code shipStorePledges}). */
  PLEDGE_DATASET,

  /** An active binding of an RSI ship to a P4K record ({@code shipStoreSlugs}). */
  STORE_SLUGS
}
