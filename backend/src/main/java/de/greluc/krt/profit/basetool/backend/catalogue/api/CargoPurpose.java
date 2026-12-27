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

/**
 * What a ship uses a mounted cargo grid for, as the P4K catalogue's {@code
 * shipBaseFacts[].cargo.mounts[].purpose} states it (REQ-P4K-031). It belongs to the mount: the
 * same grid may serve another purpose on another port.
 */
public enum CargoPurpose {

  /** The normal cargo hold. */
  FREIGHT,

  /** The storage of a workbench or fabricator, which carries no cargo. */
  CRAFTING,

  /** The storage of mined material, which carries no cargo. */
  MINING
}
