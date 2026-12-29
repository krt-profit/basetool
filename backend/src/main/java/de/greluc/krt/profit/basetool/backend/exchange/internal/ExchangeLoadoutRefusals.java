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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Outcome;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeRefDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt.Stored;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides why an op of a loadout change set is refused, for one run of {@link ExchangeLoadoutRun}
 * (REQ-LXCH-006).
 */
@RequiredArgsConstructor
final class ExchangeLoadoutRefusals {

  /** The answer to an op that names nothing the member has. */
  static final Outcome UNMATCHED = new Outcome(ExchangeOps.UNMATCHED, ExchangeReasons.UNMATCHED);

  /** The collaborators. */
  private final ExchangeLoadoutRuns with;

  /** The client, installation and member. */
  private final ExchangeCaller caller;

  /** The member's locked ships, each with whether it is a loaner. */
  private final Map<UUID, Boolean> ships;

  /**
   * Checks the ship or loaner an op names.
   *
   * @param op the op
   * @return the refusal, or {@code null} when the member holds it and it is of the kind named
   */
  @Nullable
  Outcome ofShip(@NotNull Op op) {
    UUID shipId = ExchangeIds.parse(shipField(op));
    Boolean loaner = shipId == null ? null : ships.get(shipId);
    if (loaner == null) {
      return UNMATCHED;
    }
    if (loaner == (op.loanerId() != null)) {
      return null;
    }
    return Outcome.rejected(loaner ? ExchangeReasons.IS_LOANER : ExchangeReasons.IS_SHIP);
  }

  /**
   * Checks the id a create names as the loadout's former one: it must be gone, and one that was
   * deleted elsewhere needs the member's consent.
   *
   * @param op the create
   * @param stored whether the member still has a loadout of that id
   * @return the refusal, or {@code null} when it names none or may come back
   */
  @Nullable
  Outcome ofFormer(@NotNull Op op, boolean stored) {
    if (op.loadoutId() == null) {
      return null;
    }
    if (stored) {
      return Outcome.versionConflict(null);
    }
    Optional<ExchangeChange> change = latestChange(ExchangeIds.parse(op.loadoutId()));
    if (change.isEmpty()) {
      return UNMATCHED;
    }
    if (Boolean.TRUE.equals(op.override()) || change.get().isWrittenBy(caller)) {
      return null;
    }
    ExchangePatchChangeRefDto patchChange = with.patchRemovals.patchChangeOf(change.get());
    return patchChange == null
        ? Outcome.rejected(ExchangeReasons.REMOVED_ELSEWHERE)
        : Outcome.removedByPatch(patchChange);
  }

  /**
   * Translates an attempt that stored nothing.
   *
   * @param attempt the attempt
   * @param loadoutId the loadout the op names, or {@code null}
   * @param shipId its ship
   * @param name the name the op gives the loadout
   * @return the refusal
   */
  @NotNull
  Outcome ofAttempt(
      @NotNull LoadoutAttempt<?> attempt,
      @Nullable UUID loadoutId,
      @NotNull UUID shipId,
      @NotNull String name) {
    return switch (attempt) {
      case LoadoutAttempt.Missing<?> _ -> UNMATCHED;
      case LoadoutAttempt.Stale<?> _ ->
          Outcome.versionConflict(
              loadoutId == null
                  ? null
                  : with.patchRemovals.latestPatchChangeOf(
                      caller.member(), ExchangeFeedResource.LOADOUT, loadoutId.toString()));
      case LoadoutAttempt.Refused<?> refused -> {
        String reason = ExchangeLoadoutReasons.of(refused.code());
        yield ExchangeLoadoutReasons.NAME_TAKEN.equals(reason)
            ? Outcome.taken(
                reason,
                with.states.idNamed(caller.member(), shipId, name).map(UUID::toString).orElse(null))
            : Outcome.rejectedSlots(reason, refused.slots());
      }
      case Stored<?> _ -> throw new IllegalArgumentException("The attempt stored its write");
    };
  }

  /**
   * Whether the change feed knows the loadout an op names, so that it was the member's once.
   *
   * @param op the op
   * @return {@code true} when it does
   */
  boolean isKnown(@NotNull Op op) {
    return latestChange(ExchangeIds.parse(op.loadoutId())).isPresent();
  }

  private @NotNull Optional<ExchangeChange> latestChange(@Nullable UUID loadoutId) {
    return loadoutId == null
        ? Optional.empty()
        : with.changes.findLatestForKey(
            caller.member(), ExchangeFeedResource.LOADOUT.name(), loadoutId.toString());
  }

  private static @Nullable String shipField(@NotNull Op op) {
    return op.loanerId() == null ? op.shipId() : op.loanerId();
  }

  /**
   * Reads the ship or loaner an op names, which {@link #ofShip} accepted.
   *
   * @param op the op
   * @return its id
   */
  static @NotNull UUID shipId(@NotNull Op op) {
    return Objects.requireNonNull(ExchangeIds.parse(shipField(op)));
  }
}
