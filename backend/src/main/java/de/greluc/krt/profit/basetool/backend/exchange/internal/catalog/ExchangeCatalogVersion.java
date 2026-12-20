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
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * One built snapshot version of a catalogue domain and variant, a row of {@code
 * exchange_catalog_version} (REQ-CATX-005, REQ-CATX-006); only {@link #supersededAt} ever changes.
 */
@Entity
@Table(name = "exchange_catalog_version")
@Getter
@Setter
@NoArgsConstructor
public class ExchangeCatalogVersion {

  /** The id, assigned by the builder. */
  @Id private UUID id;

  /** The domain. */
  @Enumerated(EnumType.STRING)
  @Column(name = "domain", nullable = false, length = 32, updatable = false)
  private ExchangeCatalogDomain domain;

  /** The variant. */
  @Enumerated(EnumType.STRING)
  @Column(name = "variant", nullable = false, length = 16, updatable = false)
  private ExchangeCatalogVariant variant;

  /** The snapshot version, rising by one per content change of the domain and variant. */
  @Column(name = "version", nullable = false, updatable = false)
  private long version;

  /** SHA-256 over the delivered rows and redirects. */
  @Column(name = "content_digest", nullable = false, updatable = false)
  private byte[] contentDigest;

  /** The complete entry point document as built. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "entry", nullable = false, updatable = false, columnDefinition = "jsonb")
  private String entry;

  /** The rows over all pages. */
  @Column(name = "row_count", nullable = false, updatable = false)
  private int rowCount;

  /** The pages, at least one. */
  @Column(name = "page_count", nullable = false, updatable = false)
  private int pageCount;

  /** The body size of the largest page, in bytes. */
  @Column(name = "max_page_bytes", nullable = false, updatable = false)
  private int maxPageBytes;

  /** When the version was built. */
  @Column(name = "built_at", nullable = false, updatable = false)
  private Instant builtAt;

  /** When a newer version replaced this one, or {@code null} for the current version. */
  @Column(name = "superseded_at")
  @Nullable
  private Instant supersededAt;
}
