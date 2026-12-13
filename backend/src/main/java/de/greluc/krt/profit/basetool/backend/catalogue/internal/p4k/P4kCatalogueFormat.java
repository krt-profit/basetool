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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

/** The p4kx catalogue formats the import reads (REQ-P4K-001, ADR-0446). */
public enum P4kCatalogueFormat {

  /** The full catalogue of {@code schemaVersion} 2, written by p4kx up to 0.4.x. */
  CATALOGUE_V2,

  /**
   * The reduced Basetool catalogue: envelope {@code p4kx-basetool-catalog} of {@code formatVersion}
   * 1 around a catalogue of {@code schemaVersion} 3 whose profile is that of p4kx 0.5.1 or later.
   */
  REDUCED_V1
}
