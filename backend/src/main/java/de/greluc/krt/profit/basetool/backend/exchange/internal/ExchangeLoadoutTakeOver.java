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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The {@code Idempotency-Key} a client took a shared loadout over under (REQ-LXCH-009); the
 * database removes the row with the copy.
 */
@Entity
@Table(name = "exchange_loadout_take_over")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExchangeLoadoutTakeOver {

  /** The copy the take-over created. */
  @Id
  @Column(name = "loadout_id", nullable = false, updatable = false)
  private UUID loadoutId;

  /** The member the client acted for. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** The registry client that took the loadout over. */
  @Column(name = "client_id", nullable = false, updatable = false, length = 64)
  private String clientId;

  /** The client's key, unique per member and client. */
  @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
  private String idempotencyKey;

  /** When the copy was created. */
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;
}
