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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBan;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** A stored sharing ban, written by {@link SharingBanRepository}'s statements only. */
@Entity
@Table(name = "sharing_ban")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SharingBanRow {

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "banned_at", nullable = false, updatable = false)
  private Instant bannedAt;

  /**
   * Reads the row as other modules see it.
   *
   * @return the ban
   */
  @NotNull
  SharingBan ban() {
    return new SharingBan(userId, bannedAt);
  }
}
