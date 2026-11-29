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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's side of the concept-ship marks one catalogue trigger moved (REQ-P4K-081,
 * REQ-HANGAR-006, REQ-HANGAR-030). A type that becomes a concept ship sets its ships stored {@code
 * IN_GAME} or {@code UNKNOWN} to {@code PLEDGE} and clears their fitted marks, each changed ship
 * recorded as {@code HANGAR_SHIP_UPDATED}, and its ships leave the units of unfinished missions; a
 * type that becomes flight ready again changes no ship. Each member holding a moved type is told
 * once per trigger, naming every moved type they hold, and their hangar pages refresh after the
 * commit; {@link HangarTypeStatusLiveSync} refreshes the unit overviews.
 */
@Component
@RequiredArgsConstructor
public class HangarConceptMarks implements ShipTypeStatusObserver {

  /** The {@code cause} detail of a ship change a concept mark made. */
  static final String CAUSE_CONCEPT_MARK = "CONCEPT_MARK";

  private final ShipRepository shipRepository;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
  private final LiveSyncPublisher liveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull List<ShipTypeStatusChange> changes) {
    Map<UUID, ConceptMarkShipCounts> counts = new HashMap<>();
    Map<UUID, MovedTypes> holders = new LinkedHashMap<>();
    for (ShipTypeStatusChange change : changes) {
      boolean conceptShip = change.becameConceptShip();
      if (!conceptShip && !change.becameFlightReady()) {
        continue;
      }
      List<Ship> ships =
          conceptShip
              ? shipRepository.lockAllByShipTypeId(change.shipTypeId())
              : shipRepository.findAllByShipTypeId(change.shipTypeId());
      if (ships.isEmpty()) {
        continue;
      }
      if (conceptShip) {
        counts.put(change.shipTypeId(), markConcept(ships));
      }
      String typeName = ships.getFirst().getShipType().getName();
      for (Ship ship : ships) {
        holders
            .computeIfAbsent(ship.getOwner().getId(), _ -> new MovedTypes())
            .add(typeName, conceptShip);
      }
    }
    tellHolders(holders);
    return Map.copyOf(counts);
  }

  /**
   * Brings the locked ships of a type that became a concept ship in line with it: stored {@code
   * PLEDGE}, not fitted and out of every unfinished mission. The origin lock stays as it is, so the
   * origin is editable again once the type is flight ready.
   *
   * @param ships the type's ships, locked
   * @return how many ships were set to {@code PLEDGE} and how many lost their fitted mark
   */
  @NotNull
  private ConceptMarkShipCounts markConcept(@NotNull List<Ship> ships) {
    int setToPledge = 0;
    int fittedCleared = 0;
    for (Ship ship : ships) {
      List<String> changed = new ArrayList<>(2);
      if (setsToPledge(ship.getOrigin())) {
        ship.setOrigin(ShipOrigin.PLEDGE);
        changed.add("origin");
        setToPledge++;
      }
      if (ship.isFitted()) {
        ship.setFitted(false);
        changed.add("fitted");
        fittedCleared++;
      }
      if (!changed.isEmpty()) {
        auditRecorder.record(
            AuditEventType.HANGAR_SHIP_UPDATED,
            ship.getId(),
            ship.getShipType().getName(),
            ship.getOwner().getId(),
            AuditDetails.of("changed", String.join(",", changed))
                .with("cause", CAUSE_CONCEPT_MARK));
      }
      shipLeavesMissionsObserver.shipLeaves(ship.getId(), ShipLeaveCause.NOT_FLIGHT_READY);
    }
    return new ConceptMarkShipCounts(setToPledge, fittedCleared);
  }

  /**
   * Tells each member holding a moved type once, naming every moved type they hold, and refreshes
   * their hangar pages after the commit.
   *
   * @param holders the moved types each member holds, by member
   */
  private void tellHolders(@NotNull Map<UUID, MovedTypes> holders) {
    if (holders.isEmpty()) {
      return;
    }
    ActorRef actor = userService.currentActor();
    holders.forEach((owner, types) -> {
      liveSync.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, owner),
          List.of(HangarUnitLiveSync.SHIPS));
      eventPublisher.publishEvent(
          HangarNotices.hangarChangedByCatalogue(
              owner, types.conceptShips, types.flightReady, actor));
    });
  }

  /**
   * Whether a concept mark sets a ship of this stored origin to {@code PLEDGE}.
   *
   * @param origin the ship's stored origin
   * @return {@code true} for {@code IN_GAME} and {@code UNKNOWN}
   */
  private static boolean setsToPledge(@NotNull ShipOrigin origin) {
    return switch (origin) {
      case IN_GAME, UNKNOWN -> true;
      case PLEDGE -> false;
    };
  }

  /** The names of the moved types one member holds, each list in name order. */
  private static final class MovedTypes {

    /** The member's types that became concept ships. */
    private final SortedSet<String> conceptShips = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** The member's types that became flight ready. */
    private final SortedSet<String> flightReady = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /**
     * Notes a moved type the member holds.
     *
     * @param typeName the type's name
     * @param conceptShip {@code true} when it became a concept ship, {@code false} when it became
     *     flight ready
     */
    void add(@NotNull String typeName, boolean conceptShip) {
      (conceptShip ? conceptShips : flightReady).add(typeName);
    }
  }
}
