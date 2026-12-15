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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

/**
 * An scmdb address a curator disabled (REQ-P4K-099): no read or APPLY makes an scmdb correction of
 * it until a curator enables it again. The disable keeps the value scmdb named when it was made, so
 * an APPLY notices when scmdb names another; who disabled it is in the audit trail only.
 */
@Entity
@Table(name = "p4k_scmdb_disable")
@Getter
@Setter
@NoArgsConstructor
public class ScmdbDisable extends AbstractEntity<UUID> {

  /** The surrogate key. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The kind of the addressed record, {@code ITEM} or {@code BLUEPRINT}. */
  @Enumerated(EnumType.STRING)
  @Column(name = "kind", nullable = false, length = 32, updatable = false)
  private P4kKind kind;

  /** The addressed record's GUID. */
  @Column(name = "record_guid", nullable = false, updatable = false)
  private UUID recordGuid;

  /** The field path within the record. */
  @Column(
      name = "field_path",
      nullable = false,
      length = P4kCorrectionPath.MAX_LENGTH,
      updatable = false)
  private String fieldPath;

  /** The list entry, or {@code null} for a whole field. */
  @Column(name = "list_index", updatable = false)
  @Nullable
  private Integer listIndex;

  /** The value scmdb named when the address was disabled, as canonical JSON. */
  @Column(name = "expected_value", nullable = false, columnDefinition = "TEXT", updatable = false)
  private String expectedValue;

  /** Why the address is disabled, one sentence on one line. */
  @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
  private String reason;

  /** When the address was disabled. */
  @Column(name = "disabled_at", nullable = false, updatable = false)
  private Instant disabledAt;
}
