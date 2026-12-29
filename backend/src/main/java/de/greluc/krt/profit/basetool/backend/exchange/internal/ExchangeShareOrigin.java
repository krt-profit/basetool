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
import lombok.Setter;

/** Which client started a running share; the database removes the row with the share. */
@Entity
@Table(name = "exchange_share_origin")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExchangeShareOrigin {

  /** The share's own id. */
  @Id
  @Column(name = "share_id", nullable = false, updatable = false)
  private UUID shareId;

  /** The member who shares. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** The registry client that started the share. */
  @Column(name = "client_id", nullable = false, updatable = false, length = 64)
  private String clientId;

  /** The DPoP key thumbprint of the installation. */
  @Column(name = "installation_key", nullable = false, updatable = false, length = 64)
  private String installationKey;

  /** When the client started it. */
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;
}
