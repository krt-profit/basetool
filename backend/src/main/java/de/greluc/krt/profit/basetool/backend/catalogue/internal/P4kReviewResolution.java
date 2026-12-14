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

/** An admin's decision on a P4K review case (REQ-P4K-016). */
public enum P4kReviewResolution {

  /** The row stays as it is. */
  KEEP,

  /** The row leaves every picker, like a P4K stamp, and no later match lifts it. */
  HIDE,

  /** The admin gave the material of a {@code NO_RESOURCE_GROUP} case an existing group. */
  ASSIGN,

  /** The administrator applied a verified catalogue proposal. */
  APPLIED,

  /** A later run resolved the case itself. */
  RESOLVED,

  /** The curator lifted the correction the case is about (REQ-P4K-094). */
  LIFT
}
