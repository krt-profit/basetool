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

package de.greluc.krt.profit.basetool.frontend.joborder.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.node.ObjectNode;

/**
 * Immutable terms for resuming a submitted order money command.
 *
 * @param reference the identity of this staging attempt
 * @param operationId the logical money operation used for authoritative lookup and replay
 * @param command the order money action to replay
 * @param terms the action's original wire terms
 * @param destinationNumber the display number used to restore a refused reassignment
 */
public record OrderMoneyDraft(
    @NotNull UUID reference,
    @NotNull UUID operationId,
    @NotNull Command command,
    @NotNull ObjectNode terms,
    @Nullable @Size(max = 100) String destinationNumber) {

  /** Money command paths eligible for recovery. */
  public enum Command {
    @JsonProperty("provisions")
    PROVISION,
    @JsonProperty("movements")
    MOVEMENT,
    @JsonProperty("movements/settlement")
    SETTLEMENT,
    @JsonProperty("movements/reassignment")
    REASSIGNMENT,
    @JsonProperty("corrections")
    CORRECTION,
    @JsonProperty("bank-replacement")
    BANK_REPLACEMENT
  }
}
