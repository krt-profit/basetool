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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A member's report that the game shows another value than the calculator (REQ-LCALC-009). */
@Entity
@Table(name = "loadout_value_report")
@Getter
@Builder(access = AccessLevel.PACKAGE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LoadoutValueReport implements Persistable<UUID> {

  /** The longest name of a ship type a report keeps. */
  static final int MAX_SHIP_TYPE = 255;

  /** The longest Build version. */
  static final int MAX_BUILD_VERSION = 100;

  /** The report's id. */
  @Id private UUID id;

  /** The ship type, a {@code ship_type.id} at the time of the report. */
  @Column(name = "ship_type_id", nullable = false, updatable = false)
  private UUID shipTypeId;

  /** The name of that type. */
  @Column(name = "ship_type_name", nullable = false, updatable = false, length = MAX_SHIP_TYPE)
  private String shipTypeName;

  /** The reported value. */
  @Enumerated(EnumType.STRING)
  @Column(name = "value_kind", nullable = false, updatable = false, length = 30)
  private LoadoutValueKind value;

  /** The Build it was computed from. */
  @Column(name = "build_version", nullable = false, updatable = false, length = MAX_BUILD_VERSION)
  private String buildVersion;

  /** The version of the formula contract it was computed by. */
  @Column(name = "formula_version", nullable = false, updatable = false)
  private int formulaVersion;

  /** The calculator's value. */
  @Column(name = "calculated", nullable = false, updatable = false)
  private double calculated;

  /** The value the member saw in the game. */
  @Column(name = "shown", nullable = false, updatable = false)
  private double shown;

  /** What the value was computed from. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "setup", columnDefinition = "jsonb", nullable = false, updatable = false)
  private ReportedSetup setup;

  /** The member's sentence, or {@code null}. */
  @Nullable
  @Column(name = "report_text", updatable = false, length = LoadoutShareReportRequest.MAX_TEXT)
  private String text;

  /** The reporter, an {@code app_user.id}. */
  @Column(name = "reporter_id", nullable = false)
  private UUID reporterId;

  /** When it was reported. */
  @Column(name = "reported_at", nullable = false, updatable = false)
  private Instant reportedAt;

  /** When an administrator closed it; {@code null} while it is open. */
  @Nullable
  @Column(name = "closed_at")
  private Instant closedAt;

  /** How it was closed; {@code null} while it is open. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "outcome", length = 20)
  private LoadoutReportOutcome outcome;

  /** The application stores a report once and never through the entity again. */
  @Override
  public boolean isNew() {
    return true;
  }
}
