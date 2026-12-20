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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One immutable page of a snapshot version, a row of {@code exchange_catalog_page}: its UTF-8 JSON
 * body exactly as served (REQ-CATX-005).
 */
@Entity
@Table(name = "exchange_catalog_page")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ExchangeCatalogPage {

  /** The version and the page number. */
  @EmbeddedId private Key key;

  /** The page document as UTF-8 JSON. */
  @Column(name = "body", nullable = false, updatable = false)
  private byte[] body;

  /** The body's length in bytes. */
  @Column(name = "byte_size", nullable = false, updatable = false)
  private int byteSize;

  /** The rows on the page. */
  @Column(name = "row_count", nullable = false, updatable = false)
  private int rowCount;

  /** The key of a page: its version and its number from 1. */
  @Embeddable
  @Getter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class Key implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    /** The version's id. */
    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID versionId;

    /** The page number, from 1. */
    @Column(name = "page_no", nullable = false, updatable = false)
    private int pageNo;
  }
}
