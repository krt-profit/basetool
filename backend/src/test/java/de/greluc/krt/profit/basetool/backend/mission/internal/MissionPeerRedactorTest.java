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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOriginDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPledgeDto;
import de.greluc.krt.profit.basetool.backend.identity.api.PayoutPreference;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.kernel.SquadronReferenceDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionOperationReferenceDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionStepDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnitDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link MissionPeerRedactor}, pinning exactly which fields each redaction level
 * nulls versus forwards. These are the security contract for what leaves the API to a guest
 * (REQ-SEC-021, ADR-0034); the assertions exist so a future edit to the record shapes or the
 * redactor cannot silently start (or stop) exposing a field to unauthenticated callers.
 */
class MissionPeerRedactorTest {

  private final MissionPeerRedactor redactor = new MissionPeerRedactor();

  @Test
  void cleanupUserForPeer_stripsPiiButKeepsPublicCallsignTuple() {
    UserDto full = fullUser();

    UserDto redacted = redactor.cleanupUserForPeer(full);

    assertThat(redacted.id()).isEqualTo(full.id());
    assertThat(redacted.username()).isNull();
    assertThat(redacted.displayName()).isEqualTo("Bob");
    assertThat(redacted.effectiveName()).isEqualTo("Bob");
    assertThat(redacted.rank()).isEqualTo(5);
    assertThat(redacted.inKeycloak()).isTrue();
    assertThat(redacted.version()).isEqualTo(1L);
    assertThat(redacted.email()).isNull();
    assertThat(redacted.description()).isEqualTo(full.description());
    assertThat(redacted.roles()).isNull();
    assertThat(redacted.permissions()).isNull();
    assertThat(redacted.lastReadAnnouncementId()).isNull();
    assertThat(redacted.squadron()).isEqualTo(full.squadron());
    assertThat(redacted.squadrons()).isEqualTo(full.squadrons());
    assertThat(redacted.joinDate()).isNull();
    assertThat(redacted.discordLinked()).isNull();
    assertThat(redacted.isLogistician()).isFalse();
    assertThat(redacted.isMissionManager()).isFalse();
  }

  @Test
  void cleanupParticipantForPeer_redactsUserButKeepsPayoutAndComment() {
    MissionParticipantDto participant =
        participant(fullUser(), PayoutPreference.PAYOUT, "my comment");

    MissionParticipantDto redacted = redactor.cleanupParticipantForPeer(participant);

    assertThat(redacted.user().email()).isNull();
    assertThat(redacted.user().username()).isNull();
    assertThat(redacted.payoutPreference()).isEqualTo(PayoutPreference.PAYOUT);
    assertThat(redacted.comment()).isEqualTo("my comment");
  }

  @Test
  void cleanupParticipantForPeer_toleratesNullUser() {
    MissionParticipantDto participant = participant(null, PayoutPreference.DONATE, "c");

    MissionParticipantDto redacted = redactor.cleanupParticipantForPeer(participant);

    assertThat(redacted.user()).isNull();
    assertThat(redacted.payoutPreference()).isEqualTo(PayoutPreference.DONATE);
  }

  @Test
  void cleanupMissionForPeer_forAReadingPeer_keepsOwnerAndManagersAsPeerReferences() {
    List<MissionStepDto> steps = List.of();
    SquadronReferenceDto squadron = new SquadronReferenceDto(UUID.randomUUID(), "Kartell", "KRT");
    MissionParticipantDto participant = participant(fullUser(), PayoutPreference.PAYOUT, "comment");
    MissionDto full = mission("secret plan", squadron, participant, steps, List.of(), false);

    MissionDto redacted = redactor.cleanupMissionForPeer(full);

    assertThat(redacted.owner()).isNotNull();
    assertThat(redacted.owner().id()).isEqualTo(full.owner().id());
    assertThat(redacted.owner().displayName()).isEqualTo(full.owner().displayName());
    assertThat(redacted.owner().username()).isNull();
    assertThat(redacted.managers()).hasSize(full.managers().size());
    assertThat(redacted.managers()).allSatisfy(m -> assertThat(m.username()).isNull());
    assertThat(redacted.canEdit()).isFalse();
    assertThat(redacted.canManageManagers()).isFalse();
    assertThat(redacted.description()).isEqualTo("secret plan");
    assertThat(redacted.owningSquadron()).isEqualTo(squadron);
    assertThat(redacted.operation()).isEqualTo(full.operation()).isNotNull();
    assertThat(redacted.steps()).isSameAs(steps);
    MissionParticipantDto cleaned = redacted.participants().iterator().next();
    assertThat(cleaned.user().email()).isNull();
    assertThat(cleaned.payoutPreference()).isEqualTo(PayoutPreference.PAYOUT);
    assertThat(cleaned.comment()).isEqualTo("comment");
  }

  /**
   * A peer who may manage the mission keeps its capability flag and sees the same peer-shaped list.
   */
  @Test
  void cleanupMissionForPeer_forAManagingPeer_keepsTheCapabilityFlag() {
    SquadronReferenceDto squadron = new SquadronReferenceDto(UUID.randomUUID(), "Kartell", "KRT");
    MissionParticipantDto participant = participant(fullUser(), PayoutPreference.PAYOUT, "comment");
    MissionDto full = mission("secret plan", squadron, participant, List.of(), List.of(), true);

    MissionDto redacted = redactor.cleanupMissionForPeer(full);

    assertThat(redacted.canManageManagers()).isTrue();
    assertThat(redacted.owner().id()).isEqualTo(full.owner().id());
    assertThat(redacted.participants().iterator().next().user().email()).isNull();
  }

  /**
   * The owner of each assigned unit's ship is redacted like any other user leaving the API
   * (REQ-SEC-040).
   */
  @Test
  void cleanupMissionForPeer_redactsTheOwnerOfEachAssignedUnitsShip() {
    UserDto shipOwner = fullUser();
    MissionDto full = missionWithUnit(unitWithShipOwnedBy(shipOwner));

    MissionDto redacted = redactor.cleanupMissionForPeer(full);

    UserDto owner = redacted.assignedUnits().getFirst().ship().owner();
    assertThat(owner.roles()).isNull();
    assertThat(owner.permissions()).isNull();
    assertThat(owner.email()).isNull();
    assertThat(owner.joinDate()).isNull();
    assertThat(owner.discordLinked()).isNull();
    assertThat(owner.isLogistician()).isFalse();
    assertThat(owner.isMissionManager()).isFalse();
    assertThat(owner.username()).isNull();
    assertThat(owner.rank()).isEqualTo(5);
    assertThat(redacted.assignedUnits().getFirst().name()).isEqualTo("Alpha");
    assertThat(redacted.assignedUnits().getFirst().ship().name()).isEqualTo("Rocinante");
  }

  /** A peer never sees the ship owner's pledge data or origin (REQ-HANGAR-015, REQ-HANGAR-017). */
  @Test
  void cleanupMissionForPeer_dropsTheShipsPledgeAndOrigin() {
    MissionDto redacted =
        redactor.cleanupMissionForPeer(missionWithUnit(unitWithShipOwnedBy(fullUser())));

    ShipDto ship = redacted.assignedUnits().getFirst().ship();
    assertThat(ship.pledge()).isNull();
    assertThat(ship.origin()).isNull();
  }

  /** A peer sees that a unit flies a loaner, which carries no pledge data or origin. */
  @Test
  void cleanupMissionForPeer_keepsTheLoanerMark() {
    MissionDto redacted =
        redactor.cleanupMissionForPeer(missionWithUnit(unitWithShip(fullUser(), true)));

    assertThat(redacted.assignedUnits().getFirst().ship().loaner()).isTrue();
  }

  /** A unit without an assigned ship must not blow up the redaction pass. */
  @Test
  void cleanupUnitForPeer_toleratesAUnitWithoutAShip() {
    MissionUnitDto unit =
        new MissionUnitDto(
            UUID.randomUUID(), "Bravo", null, null, 12.5, false, null, "note", 1L, List.of());

    MissionUnitDto redacted = redactor.cleanupUnitForPeer(unit);

    assertThat(redacted.ship()).isNull();
    assertThat(redacted.name()).isEqualTo("Bravo");
    assertThat(redacted.frequency()).isEqualTo(12.5);
  }

  private static MissionUnitDto unitWithShipOwnedBy(UserDto owner) {
    return unitWithShip(owner, false);
  }

  private static MissionUnitDto unitWithShip(UserDto owner, boolean loaner) {
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "Rocinante",
            null,
            "LTI",
            null,
            true,
            owner,
            new SquadronReferenceDto(UUID.randomUUID(), "Squadron", "SQ"),
            1L,
            0L,
            new ShipPledgeDto("1001", LocalDate.of(2026, 1, 2), BigDecimal.TEN, "USD", true, true),
            new ShipOriginDto(ShipOrigin.IN_GAME, false),
            false,
            loaner,
            null,
            false);
    return new MissionUnitDto(
        UUID.randomUUID(), "Alpha", null, ship, 8.5, true, null, "note", 1L, List.of());
  }

  private static MissionDto missionWithUnit(MissionUnitDto unit) {
    SquadronReferenceDto squadron = new SquadronReferenceDto(UUID.randomUUID(), "Kartell", "KRT");
    MissionParticipantDto participant = participant(fullUser(), PayoutPreference.PAYOUT, "comment");
    return mission("secret plan", squadron, participant, List.of(), List.of(unit));
  }

  private static UserDto fullUser() {
    return new UserDto(
        UUID.randomUUID(),
        "bob.callsign",
        "Bob",
        "Bob",
        "bob@example.invalid",
        5,
        "desc",
        Set.of("ROLE_KRT_MEMBER"),
        Set.of("HANGAR_READ"),
        UUID.randomUUID(),
        true,
        true,
        true,
        new SquadronReferenceDto(UUID.randomUUID(), "Squadron", "SQ"),
        List.of(new SquadronReferenceDto(UUID.randomUUID(), "Squadron", "SQ")),
        1L,
        LocalDate.EPOCH,
        true);
  }

  private static MissionParticipantDto participant(
      UserDto user, PayoutPreference payout, String comment) {
    return new MissionParticipantDto(
        UUID.randomUUID(), user, null, null, null, null, comment, null, null, payout, 1L);
  }

  private static MissionDto mission(
      String description,
      SquadronReferenceDto squadron,
      MissionParticipantDto participant,
      List<MissionStepDto> steps) {
    return mission(description, squadron, participant, steps, List.of(), true);
  }

  private static MissionDto mission(
      String description,
      SquadronReferenceDto squadron,
      MissionParticipantDto participant,
      List<MissionStepDto> steps,
      List<MissionUnitDto> assignedUnits) {
    return mission(description, squadron, participant, steps, assignedUnits, true);
  }

  /**
   * Builds the unredacted mission the pass is run against.
   *
   * @param description the free-text description a peer is allowed to keep
   * @param squadron the owning org unit shorthand
   * @param participant the single roster row, carrying the nested user whose PII is stripped
   * @param steps the mission steps, forwarded by identity so a test can assert on sameness
   * @param assignedUnits the assigned units, whose nested ship owner is redacted separately
   * @param managing the value for both {@code canEdit} and {@code canManageManagers} for this
   *     caller
   * @return a fully populated {@link MissionDto}
   */
  private static MissionDto mission(
      String description,
      SquadronReferenceDto squadron,
      MissionParticipantDto participant,
      List<MissionStepDto> steps,
      List<MissionUnitDto> assignedUnits,
      boolean managing) {
    UserReferenceDto owner = new UserReferenceDto(UUID.randomUUID(), "owner", "Owner", "Owner", 9);
    return new MissionDto(
        UUID.randomUUID(),
        "Operation X",
        description,
        "https://cal.example.invalid",
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        false,
        Set.of(participant),
        assignedUnits,
        List.of(),
        new MissionOperationReferenceDto(UUID.randomUUID(), "Op Nord"),
        owner,
        Set.of(new UserReferenceDto(UUID.randomUUID(), "mgr", "Mgr", "Mgr", 8)),
        managing,
        managing,
        1L,
        2L,
        3L,
        4L,
        3,
        4,
        squadron,
        5L,
        new UserReferenceDto(UUID.randomUUID(), "lead", "Lead", "Lead", 7),
        "Guest Lead",
        6L,
        steps,
        7L,
        List.of(),
        8L,
        "Meeting Point A",
        null);
  }
}
