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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a cargo grid holds (REQ-P4K-119).
 *
 * @param capacityScu the capacity in SCU
 * @param miningOnly whether the grid holds only mined material, or {@code null} when not stated
 * @param containerScu the container sizes in SCU the grid takes, ascending; empty for a grid that
 *     takes none, {@code null} when the catalogue does not state enough to judge it
 */
@Embeddable
public record CargoGridValues(
    @Column(name = "capacity_scu") @NotNull Double capacityScu,
    @Column(name = "mining_only") @Nullable Boolean miningOnly,
    @JdbcTypeCode(SqlTypes.ARRAY)
        @Column(name = "container_scu", columnDefinition = "double precision[]")
        @Nullable
        @Unmodifiable
        List<Double> containerScu) {

  /**
   * Copies the container sizes.
   *
   * @param capacityScu the capacity in SCU
   * @param miningOnly whether the grid holds only mined material
   * @param containerScu the container sizes in SCU
   */
  public CargoGridValues {
    containerScu = containerScu == null ? null : List.copyOf(containerScu);
  }
}
