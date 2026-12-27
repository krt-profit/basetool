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

import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.jetbrains.annotations.Nullable;

/**
 * A change set the ingest gateway staged because the mass-change guard held it back, as the
 * member's browser session hands it back for a preview or a confirmation (REQ-XCH-021).
 *
 * @param clientId the client that sent it
 * @param installationKey the installation that sent it
 * @param resource {@code blueprints}, {@code stock}, {@code ships}, {@code org-stock}, {@code
 *     refinery-orders}, {@code loaners}, {@code loadouts} or {@code loadout-notes}
 * @param changeSet the change set as the client sent it, as JSON, at most {@link
 *     #MAX_CHANGE_SET_LENGTH} characters
 * @param stagedAt when the gateway staged it, in UTC
 * @param idempotencyKey the key the client sent it under, or {@code null} when none was staged
 */
public record ConnectedAppMassChangeRequestDto(
    @NotBlank @Size(max = 64) String clientId,
    @NotBlank @Size(max = 64) String installationKey,
    @NotBlank
        @Pattern(
            regexp =
                "^(blueprints|stock|ships|org-stock|refinery-orders|loaners|loadout(s|-notes))$")
        String resource,
    @NotBlank @Size(max = MAX_CHANGE_SET_LENGTH) String changeSet,
    @NotNull Instant stagedAt,
    @Nullable @Pattern(regexp = ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_PATTERN)
        String idempotencyKey) {

  /** The longest staged change set a preview or confirmation accepts, in characters. */
  public static final int MAX_CHANGE_SET_LENGTH = 524_288;
}
