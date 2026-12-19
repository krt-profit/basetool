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

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The kind of one step of a recipe slot path, written in the lower-case form of the p4kx formula
 * contract ("Quality key").
 */
public enum BlueprintSlotStepType {
  /** The tier's mandatory cost; only a first step. */
  @JsonProperty("mandatory")
  MANDATORY,
  /** One of the tier's optional costs; only a first step. */
  @JsonProperty("optional")
  OPTIONAL,
  /** One option of the selection the previous step names. */
  @JsonProperty("option")
  OPTION
}
