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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * A client write kept under its idempotency key, so a repeat of it is answered with its result and
 * writes nothing (REQ-XCH-045, ADR-0503).
 */
@Entity
@Table(name = "exchange_keyed_write")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExchangeKeyedWrite implements Persistable<UUID> {

  /** The row's id. */
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  /** The member the client wrote for. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** The registry client that wrote. */
  @Column(name = "client_id", nullable = false, updatable = false, length = 64)
  private String clientId;

  /** The key the client sent the write under, unique per member and client. */
  @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
  private String idempotencyKey;

  /** The SHA-256 of the operation and the content, in lower-case hex. */
  @Column(name = "content_hash", nullable = false, updatable = false, length = 64)
  private String contentHash;

  /** The kept result as JSON. */
  @Column(name = "result", nullable = false, updatable = false)
  private String result;

  /** When the write ran. */
  @Column(name = "recorded_at", nullable = false, updatable = false)
  private Instant recordedAt;

  /** Whether the row is in the database already. */
  @Transient private boolean stored;

  /**
   * Returns the row's id, assigned before the insert.
   *
   * @return the id
   */
  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return !stored;
  }

  /** Notes that the row is in the database, once it was inserted or read. */
  @PostPersist
  @PostLoad
  void markStored() {
    stored = true;
  }
}
