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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import jakarta.validation.constraints.Size;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * The org unit a ship upsert names (REQ-XCH-017): read from a JSON string, or from an explicit JSON
 * {@code null} as the choice of no unit. A field the op leaves out reads as no choice at all, a
 * Java {@code null}.
 *
 * @param orgUnitId the unit's id as the client sent it, or {@code null} for none
 */
@JsonDeserialize(using = ExchangeOrgUnitChoice.Reader.class)
public record ExchangeOrgUnitChoice(@Nullable @Size(min = 1, max = 128) String orgUnitId) {

  /** Reads a unit id, an explicit {@code null} and an absent field apart. */
  static final class Reader extends ExchangeChoiceReader<ExchangeOrgUnitChoice> {

    /** Creates the reader. */
    Reader() {
      super(ExchangeOrgUnitChoice.class, ExchangeOrgUnitChoice::new);
    }
  }
}
