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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOpenedShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSharedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTakenOverLoadoutDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutShared;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutTakeOverRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedLoadoutView;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shares, opens and takes over loadouts by code for a client (REQ-LXCH-009). The rules, the audit
 * and the member's one budget for lookups are those of the web.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoadoutShareService {

  private final ExchangeGate gate;
  private final LoadoutSharing sharing;
  private final LoadoutStateReader states;
  private final ShareLookup lookup;
  private final ShipCommands shipCommands;
  private final HeldShipRepository ships;
  private final ShipLockWait shipWait;
  private final ExchangeShareOriginRepository origins;
  private final ExchangeLoadoutTakeOverKeys takeOverKeys;
  private final ExchangeJournalService journal;
  private final ExchangeLiveSync liveSync;
  private final ExchangeHangarMetrics metrics;
  private final Clock clock;

  /**
   * Shares one of the member's loadouts and keeps which client started the share. A loadout that is
   * shared already keeps its code and stays the share of whoever started it.
   *
   * @param caller the client, installation and member
   * @param loadoutId the loadout
   * @return the running share
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   * @throws SharingRefusedException {@code 409 SHARING_BANNED} for a member who may not share
   * @throws ExchangeProblemException {@code 409 LOADOUT_DORMANT}
   */
  @Transactional
  public @NotNull ExchangeLoadoutShareDto share(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    LoadoutShared shared;
    try {
      shared = sharing.share(caller.member(), loadoutId);
    } catch (LoadoutRefusedException refused) {
      throw refusal(refused);
    }
    if (shared.started()) {
      origins.save(
          ExchangeShareOrigin.builder()
              .shareId(shared.shareId())
              .userId(caller.member())
              .clientId(caller.clientId())
              .installationKey(caller.installationKey())
              .createdAt(clock.instant())
              .build());
      metrics.countShareStarted(caller.clientId());
      liveSync.loadoutsChanged(caller.member());
    }
    return new ExchangeLoadoutShareDto(loadoutId.toString(), shared.code().value());
  }

  /**
   * Ends the share of one of the member's loadouts, whoever started it; without one nothing
   * happens.
   *
   * @param caller the client, installation and member
   * @param loadoutId the loadout
   * @return the loadout without a share
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown loadout and another member's
   */
  @Transactional
  public @NotNull ExchangeLoadoutShareDto end(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    sharing.end(caller.member(), loadoutId);
    liveSync.loadoutsChanged(caller.member());
    return new ExchangeLoadoutShareDto(loadoutId.toString(), null);
  }

  /**
   * Opens a share code; every call costs the member one lookup.
   *
   * @param caller the client, installation and member
   * @param code the code as typed
   * @param authentication the same caller with its capabilities
   * @return the kind of the share, with the content of a loadout for a client that may read them
   * @throws ExchangeProblemException {@code 404 SHARE_NOT_FOUND} when the code opens nothing
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeOpenedShareDto open(
      @NotNull ExchangeCaller caller,
      @NotNull String code,
      @NotNull Authentication authentication) {
    OpenedShare share = opened(caller, code);
    if (share.target().kind() != ShareKind.LOADOUT) {
      return new ExchangeOpenedShareDto(share.target().kind(), null);
    }
    SharedLoadoutView loadout =
        sharing.view(share).orElseThrow(ExchangeProblemException::shareNotFound);
    if (!gate.holds(ExchangeCapability.LOADOUTS_READ, authentication)) {
      return new ExchangeOpenedShareDto(ShareKind.LOADOUT, null);
    }
    metrics.countRead(caller.clientId(), HangarExchangeReadRoute.LOADOUT_SHARED);
    return new ExchangeOpenedShareDto(ShareKind.LOADOUT, answer(loadout));
  }

  /**
   * Copies a shared loadout onto a ship or loaner of the member, which costs one lookup, and
   * journals it as the client's create. The ship is locked before the code is looked up, so an
   * unknown ship costs none. A key the client already took a loadout over under answers that copy
   * as it is, costs no lookup and writes nothing; once the copy is deleted, it copies again.
   *
   * @param caller the client, installation and member
   * @param request the code, the ship and the name
   * @param idempotencyKey the client's key of the take-over
   * @return the new loadout, or the one an earlier take-over under the key created
   * @throws BadRequestException when not exactly one ship is named
   * @throws NotFoundException {@code 404 NOT_FOUND} for an unknown ship and another member's
   * @throws ExchangeProblemException {@code 404 SHARE_NOT_FOUND}, or the {@code 409} of the rule
   *     that refuses the copy
   * @throws ShipsBusyException {@code 409 HANGAR_LOANERS_BUSY} when another write holds the ship
   */
  @Transactional
  public @NotNull ExchangeTakenOverLoadoutDto takeOver(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoadoutTakeOverRequest request,
      @NotNull String idempotencyKey) {
    if ((request.shipId() == null) == (request.loanerId() == null)) {
      throw new BadRequestException("Name exactly one of shipId and loanerId");
    }
    shipCommands.lockLoaners(caller.member());
    Optional<LoadoutState> earlier =
        takeOverKeys.copyUnder(caller, idempotencyKey).flatMap(copy -> stateOf(caller, copy));
    if (earlier.isPresent()) {
      return takenOver(earlier.get());
    }
    UUID shipId = lockedShip(caller, request);
    OpenedShare share = opened(caller, Objects.requireNonNullElse(request.code(), ""));
    UUID loadoutId = copied(caller, request, shipId, share);
    LoadoutState created = stateOf(caller, loadoutId).orElseThrow();
    takeOverKeys.keep(caller, idempotencyKey, loadoutId);
    journal.record(
        caller,
        UUID.randomUUID(),
        ExchangeJournalAction.LOADOUT_CREATE,
        loadoutId.toString(),
        false,
        null,
        created);
    liveSync.loadoutsChanged(caller.member());
    return takenOver(created);
  }

  private @NotNull Optional<LoadoutState> stateOf(
      @NotNull ExchangeCaller caller, @NotNull UUID loadoutId) {
    return Optional.ofNullable(states.of(caller.member(), List.of(loadoutId)).get(loadoutId));
  }

  private static @NotNull ExchangeTakenOverLoadoutDto takenOver(@NotNull LoadoutState copy) {
    return new ExchangeTakenOverLoadoutDto(
        copy.id().toString(), copy.name(), copy.counters().label(), copy.counters().equipment());
  }

  private @NotNull UUID lockedShip(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutTakeOverRequest request) {
    boolean loaner = request.loanerId() != null;
    UUID id = ExchangeIds.parse(loaner ? request.loanerId() : request.shipId());
    List<Ship> held =
        id == null
            ? List.of()
            : shipWait.bounded(() -> ships.lockAllHeldByOrderById(List.of(id), caller.member()));
    return Entities.require(
            held.stream().filter(ship -> ship.isLoaner() == loaner).findFirst(),
            "The ship is unknown to the member.")
        .getId();
  }

  private @NotNull UUID copied(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoadoutTakeOverRequest request,
      @NotNull UUID shipId,
      @NotNull OpenedShare share) {
    try {
      return sharing.takeOver(caller.member(), share, shipId, request.name()).id();
    } catch (NotFoundException _) {
      throw ExchangeProblemException.shareNotFound();
    } catch (LoadoutTakeOverRefusedException refused) {
      throw switch (refused.getProblemCode()) {
        case LOADOUT_SHARE_OF_OTHER_SHIP_TYPE -> ExchangeProblemException.shipTypeMismatch(refused);
        case LOADOUT_SHARE_STALE -> ExchangeProblemException.shareNotCopyable(refused);
      };
    } catch (LoadoutRefusedException refused) {
      throw refusal(refused);
    }
  }

  private @NotNull OpenedShare opened(@NotNull ExchangeCaller caller, @NotNull String code) {
    try {
      return lookup.open(code, caller.member());
    } catch (NotFoundException _) {
      throw ExchangeProblemException.shareNotFound();
    }
  }

  private static @NotNull ExchangeProblemException refusal(
      @NotNull LoadoutRefusedException refused) {
    return new ExchangeProblemException(
        refused.getProblemCode().status(),
        ExchangeLoadoutReasons.of(refused.getProblemCode()),
        "The loadout module refused the write.",
        refused);
  }

  private static @NotNull ExchangeSharedLoadoutDto answer(@NotNull SharedLoadoutView loadout) {
    return new ExchangeSharedLoadoutDto(
        loadout.name(),
        loadout.shipTypeId().toString(),
        loadout.buildVersion(),
        loadout.dormant(),
        ExchangeResolvedSlots.paint(loadout.paint()),
        ExchangeResolvedSlots.of(loadout.slots()),
        ExchangeResolvedSlots.weaponGroups(loadout.slots()),
        loadout.entriesWithoutSlot());
  }
}
