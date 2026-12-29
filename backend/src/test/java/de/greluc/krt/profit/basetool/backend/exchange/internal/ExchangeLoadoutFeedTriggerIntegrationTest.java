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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loadout feed's triggers against Postgres: whatever changes a loadout, its ship, its active
 * mark, its share or its notes is sequenced for the ship's owner and for no one else (REQ-LXCH-003,
 * REQ-XCH-013).
 */
@SpringBootTest
@Transactional
class ExchangeLoadoutFeedTriggerIntegrationTest {

  /** A code of the shape the share codes have. */
  private static final String CODE = "0123456789";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ExchangeChangeRepository changeRepository;

  private HangarFixtures fixtures;
  private User alice;
  private User bob;
  private ShipType type;
  private UUID ship;
  private UUID first;
  private UUID second;

  @BeforeEach
  void setUp() {
    fixtures = HangarFixtures.of(context).withTag("loadout-feed");
    alice = fixtures.user("alice");
    bob = fixtures.user("bob");
    type = fixtures.shipType("Cutter " + UUID.randomUUID(), true);
    ship = fixtures.ship(alice, type).getId();
    first = loadout(ship, 1);
    second = loadout(ship, 2);
    clearFeed();
  }

  @Test
  void aLoadoutIsSequencedByItsIdWhenItIsCreatedChangedAndDeleted() {
    UUID third = loadout(ship, 3);
    jdbc.update("UPDATE ship_loadout SET version = version + 1 WHERE id = ?", third);
    jdbc.update("DELETE FROM ship_loadout WHERE id = ?", third);

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactly(third.toString(), third.toString(), third.toString());
    assertThat(changeRepository.findAllByUserIdOrderBySeqAsc(bob.getId())).isEmpty();
  }

  @Test
  void aShipTakenByAPatchChangeTakesItsLoadoutsAlongUnderThatPatchChange() {
    UUID patchChange = UUID.randomUUID();
    source("patch|" + patchChange);

    jdbc.update("DELETE FROM ship WHERE id = ?", ship);

    assertThat(entries(alice, ExchangeFeedResource.LOADOUT))
        .allSatisfy(entry -> {
          assertThat(entry.getSourceChannel()).isEqualTo("patch");
          assertThat(entry.getSourcePatchChange()).isEqualTo(patchChange);
        })
        .extracting(ExchangeChange::getEntityKey)
        .containsExactlyInAnyOrder(first.toString(), second.toString());
  }

  @Test
  void aShipThatChangesItsOwnerLeavesOneFeedAndEntersTheOther() {
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", bob.getId(), ship);

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
    assertThat(keys(bob, ExchangeFeedResource.LOADOUT))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
  }

  @Test
  void aShipThatChangesItsTypeAnnouncesItsLoadoutsAndARenameDoesNot() {
    UUID other = fixtures.shipType("Titan " + UUID.randomUUID(), true).getId();

    jdbc.update("UPDATE ship SET name = 'Renamed' WHERE id = ?", ship);
    assertThat(keys(alice, ExchangeFeedResource.LOADOUT)).isEmpty();

    jdbc.update("UPDATE ship SET ship_type_id = ? WHERE id = ?", other, ship);
    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
  }

  @Test
  void aChangedActiveMarkAnnouncesEveryLoadoutOfTheShipUnderTheChangesSource() {
    UUID patchChange = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at) VALUES (?, ?, now())",
        ship,
        first);
    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
    clearFeed();
    source("patch|" + patchChange);

    jdbc.update("UPDATE ship_active_loadout SET loadout_id = NULL WHERE ship_id = ?", ship);

    assertThat(entries(alice, ExchangeFeedResource.LOADOUT))
        .allSatisfy(entry -> assertThat(entry.getSourcePatchChange()).isEqualTo(patchChange))
        .extracting(ExchangeChange::getEntityKey)
        .containsExactlyInAnyOrder(first.toString(), second.toString());
  }

  @Test
  void aNoteWriteIsSequencedApartFromTheLoadout() {
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, 'a', 'x')",
        UUID.randomUUID(),
        first);
    jdbc.update("UPDATE ship_loadout_note SET note = 'y' WHERE loadout_id = ?", first);
    jdbc.update("DELETE FROM ship_loadout_note WHERE loadout_id = ?", first);

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT_NOTE))
        .containsExactly(first.toString(), first.toString(), first.toString());
    assertThat(keys(alice, ExchangeFeedResource.LOADOUT)).isEmpty();
  }

  @Test
  void notesThatGoWithTheirLoadoutAreNotSequenced() {
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, 'a', 'x')",
        UUID.randomUUID(),
        first);
    clearFeed();

    jdbc.update("DELETE FROM ship_loadout WHERE id = ?", first);

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT_NOTE)).isEmpty();
    assertThat(keys(alice, ExchangeFeedResource.LOADOUT)).containsExactly(first.toString());
  }

  @Test
  void aShareAnnouncesItsLoadoutWhenItStartsAndEnds() {
    jdbc.update("INSERT INTO issued_share_code (code) VALUES (?)", CODE);
    jdbc.update(
        "INSERT INTO share_code (id, code, kind, target_id, owner_id)"
            + " VALUES (?, ?, 'LOADOUT', ?, ?)",
        UUID.randomUUID(),
        CODE,
        first,
        alice.getId());
    jdbc.update("DELETE FROM share_code WHERE code = ?", CODE);

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactly(first.toString(), first.toString());
  }

  @Test
  void aTypeAnnouncesItsLoadoutsOfEveryMemberOncePerTransaction() {
    UUID bobs = loadout(fixtures.ship(bob, type).getId(), 1);
    ShipType other = fixtures.shipType("Aurora " + UUID.randomUUID(), true);
    loadout(fixtures.ship(bob, other).getId(), 1);
    clearFeed();

    assertThat(changeRepository.announceLoadoutsOfType(type.getId())).isEqualTo(3);
    assertThat(changeRepository.announceLoadoutsOfType(type.getId())).isZero();

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
    assertThat(keys(bob, ExchangeFeedResource.LOADOUT)).containsExactly(bobs.toString());
  }

  @Test
  void aChangedStatusAnnouncesTheNamedLoadoutsOncePerTransactionAndNoOther() {
    UUID bobs = loadout(fixtures.ship(bob, type).getId(), 1);
    clearFeed();

    context.publishEvent(new LoadoutStatusesChanged(List.of(first, bobs, UUID.randomUUID())));
    context.publishEvent(new LoadoutStatusesChanged(List.of(first)));

    assertThat(keys(alice, ExchangeFeedResource.LOADOUT)).containsExactly(first.toString());
    assertThat(keys(bob, ExchangeFeedResource.LOADOUT)).containsExactly(bobs.toString());
  }

  @Test
  void anAccountThatIsDeletedLeavesNoEntryBehind() {
    jdbc.update("DELETE FROM ship WHERE owner_id = ?", alice.getId());
    jdbc.update("DELETE FROM app_user WHERE id = ?", alice.getId());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM exchange_change WHERE user_id = ? OR entity_key IN (?, ?)",
                Integer.class,
                alice.getId(),
                first.toString(),
                second.toString()))
        .isZero();
  }

  /**
   * Saves a loadout.
   *
   * @param shipId its ship
   * @param place its place on the ship
   * @return its id
   */
  private @NotNull UUID loadout(@NotNull UUID shipId, int place) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, ?, ?)",
        id,
        shipId,
        place,
        "Loadout " + place);
    return id;
  }

  /** Empties the feed of both members. */
  private void clearFeed() {
    jdbc.update("DELETE FROM exchange_change WHERE user_id IN (?, ?)", alice.getId(), bob.getId());
  }

  /**
   * Attributes the transaction's writes.
   *
   * @param source the source as the backend states it
   */
  private void source(@NotNull String source) {
    jdbc.queryForObject(
        "SELECT set_config('basetool.change_source', ?, true)", String.class, source);
  }

  /**
   * Lists the keys of a member's entries of a resource.
   *
   * @param member the member
   * @param resource the resource
   * @return the keys in sequence order
   */
  private @NotNull List<@Nullable String> keys(
      @NotNull User member, @NotNull ExchangeFeedResource resource) {
    return entries(member, resource).stream().map(ExchangeChange::getEntityKey).toList();
  }

  /**
   * Lists a member's entries of a resource.
   *
   * @param member the member
   * @param resource the resource
   * @return the entries in sequence order
   */
  private @NotNull List<ExchangeChange> entries(
      @NotNull User member, @NotNull ExchangeFeedResource resource) {
    return changeRepository.findAllByUserIdOrderBySeqAsc(member.getId()).stream()
        .filter(entry -> entry.getResource() == resource)
        .toList();
  }
}
