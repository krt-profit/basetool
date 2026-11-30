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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

/**
 * One kept revision of the RSI loaner article: a period in which the article's body had one content
 * hash (REQ-HANGAR-023). The raw body never leaves the backend.
 */
@Entity
@Table(name = "loaner_matrix_revision")
@Getter
@Setter
@NoArgsConstructor
public class LoanerMatrixRevision {

  /** Stable identity, generated on persist. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** Optimistic-lock counter of the read bookkeeping. */
  @Version private Long version;

  /** When a read first returned this content. */
  @Column(name = "first_read_at", nullable = false)
  private Instant firstReadAt;

  /** When a read last confirmed this content, by a {@code 304} or the same hash. */
  @Column(name = "last_read_at", nullable = false)
  private Instant lastReadAt;

  /** The article's {@code updated_at} when this content was first read. */
  @Column(name = "article_updated_at", nullable = false)
  private Instant articleUpdatedAt;

  /** The "Last Updated" line as plain text, absent when the body has none. */
  @Nullable
  @Column(length = 200)
  private String stamp;

  /** The {@code ETag} of the latest response that returned this content, if it carried one. */
  @Nullable
  @Column(length = 256)
  private String etag;

  /** SHA-256 of the raw body in lower-case hex; a new hash starts a new revision. */
  @Column(name = "content_hash", nullable = false, length = 64)
  private String contentHash;

  /** The article's HTML body as read, at most 1 MiB. */
  @Column(name = "raw_body", nullable = false, columnDefinition = "TEXT")
  private String rawBody;

  /** The number of table rows below the header. */
  @Column(name = "row_count", nullable = false)
  private int rowCount;

  /**
   * When a rollback set this revision aside while it was pending (REQ-HANGAR-039), absent for every
   * other revision; a revision set aside is never pending again.
   */
  @Nullable
  @Column(name = "set_aside_at")
  private Instant setAsideAt;
}
