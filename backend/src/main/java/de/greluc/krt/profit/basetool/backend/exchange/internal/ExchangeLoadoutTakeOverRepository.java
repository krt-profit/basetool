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

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** The keys of the take-overs whose copy still exists (REQ-LXCH-009). */
public interface ExchangeLoadoutTakeOverRepository
    extends JpaRepository<ExchangeLoadoutTakeOver, UUID> {

  /**
   * Finds the take-over a client made for a member under a key.
   *
   * @param userId the member
   * @param clientId the client
   * @param idempotencyKey the client's key
   * @return the take-over, or empty when there was none or its copy is deleted
   */
  Optional<ExchangeLoadoutTakeOver> findByUserIdAndClientIdAndIdempotencyKey(
      UUID userId, String clientId, String idempotencyKey);
}
