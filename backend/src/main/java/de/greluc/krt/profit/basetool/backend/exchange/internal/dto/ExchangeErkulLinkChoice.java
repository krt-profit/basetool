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

import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * The Erkul link an update of a loadout names (REQ-LXCH-006): a JSON string, or an explicit JSON
 * {@code null} as the choice of no link. A field the op leaves out reads as no choice at all, a
 * Java {@code null}.
 *
 * @param erkulUrl the link as the client sent it, or {@code null} for none
 */
@JsonDeserialize(using = ExchangeErkulLinkChoice.Reader.class)
public record ExchangeErkulLinkChoice(@Nullable String erkulUrl) {

  /** Reads a link, an explicit {@code null} and an absent field apart. */
  static final class Reader extends ExchangeChoiceReader<ExchangeErkulLinkChoice> {

    /** Creates the reader. */
    Reader() {
      super(ExchangeErkulLinkChoice.class, ExchangeErkulLinkChoice::new);
    }
  }
}
