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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A client's batch of loaner changes, as the ingest gateway relays it after checking it against
 * {@code change-set.schema.json#/$defs/loanerChangeSet} (REQ-XCH-060).
 *
 * @param ops the ops, applied in order
 * @param dryRun whether to plan and report without writing
 */
public record ExchangeLoanerChangeSet(
    @NotNull @Size(min = 1, max = 500) List<@NotNull @Valid Op> ops, boolean dryRun)
    implements ExchangeOpSet<ExchangeLoanerChangeSet.Op> {

  /** The op that writes a loaner's location, fitted mark and unit. */
  public static final String UPDATE = "update";

  /** The op that hides a loaner. */
  public static final String HIDE = "hide";

  /** The op that shows a hidden loaner again. */
  public static final String SHOW = "show";

  @Override
  public boolean removes(@org.jetbrains.annotations.NotNull Op op) {
    return false;
  }

  /**
   * One loaner op; {@code version} and the fields after it belong to {@code update}.
   *
   * @param opId the client's id for the op, echoed in the result, or {@code null}
   * @param op {@code update}, {@code hide} or {@code show}
   * @param loanerId the loaner, as the loaner feed names it
   * @param version the loaner's version the client last saw; required for {@code update}
   * @param location the location an {@code update} writes, or {@code null} for none
   * @param fitted whether the loaner is fitted, or {@code null} to keep it
   * @param orgUnit the org unit an {@code update} puts the loaner in, possibly none; {@code null}
   *     when the op leaves the field out, which keeps the stored unit
   * @param orgUnitVersion the loaner's unit counter the client last saw; required to change the
   *     unit
   */
  @Schema(name = "ExchangeLoanerOp")
  public record Op(
      @Nullable @Size(min = 1, max = 64) String opId,
      @NotNull @Pattern(regexp = "^(update|hide|show)$") String op,
      @NotNull @Size(min = 1, max = 128) String loanerId,
      @Nullable @Min(0) Long version,
      @Nullable @Valid ExchangeLocationRef location,
      @Nullable Boolean fitted,
      @Nullable
          @Valid
          @Schema(
              implementation = String.class,
              nullable = true,
              minLength = 1,
              maxLength = 128,
              description = "The loaner's org unit; null for none, absent to keep it")
          ExchangeOrgUnitChoice orgUnit,
      @Nullable @Min(0) Long orgUnitVersion) {}
}
