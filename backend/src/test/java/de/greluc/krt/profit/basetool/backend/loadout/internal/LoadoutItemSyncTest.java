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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UexCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiItemSyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexItemSyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * An item the SC Wiki or UEX drops or lists again names the loadouts that hold it, in the
 * transaction of the sync's write (REQ-LXCH-003).
 */
@SpringBootTest
@RecordApplicationEvents
class LoadoutItemSyncTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final int UEX_CATEGORY = 990_821;

  @Autowired private ScWikiItemSyncService wiki;
  @Autowired private UexItemSyncService uex;
  @Autowired private LoadoutItemSelectability observer;
  @Autowired private LoadoutCommands commands;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final UUID gameUuid = UUID.randomUUID();
  private EquipmentFixtures parts;
  private User member;
  private UUID ship;
  private UUID loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("ItemSync" + UUID.randomUUID()).withCommitted(committed);
    parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type).getId();
    loadout = withShield("Escort");
  }

  @Test
  void anItemTheWikiDrops_andListsAgain_isAnnouncedEachTime() {
    itemIs("external_uuid = ?, scwiki_synced_at = now()", gameUuid);

    wiki.markBackfillOrphansWithinTransaction(everyOtherWikiItem(), Instant.now());
    assertThat(named()).containsExactly(loadout);

    wiki.restoreKnownItemsWithinTransaction(Set.of(gameUuid), UUID.randomUUID(), Instant.now());
    assertThat(named()).containsExactly(loadout, loadout);

    wiki.restoreKnownItemsWithinTransaction(Set.of(gameUuid), UUID.randomUUID(), Instant.now());
    assertThat(named()).as("nothing changed").hasSize(2);
  }

  @Test
  void aSourcelessItemAnyWikiPassFillsAgain_isAnnounced() {
    itemIs("external_uuid = ?, scwiki_synced_at = now(), scwiki_deleted_at = now()", gameUuid);

    wiki.fillClosureItemWithinTransaction(
        UUID.randomUUID(), gameUuid, wikiListing(), Instant.now());
    assertThat(named()).containsExactly(loadout);

    itemIs("scwiki_deleted_at = now()");
    wiki.upsertBackfillItemWithinTransaction(
        wikiListing(), GameItemKind.GENERIC, UUID.randomUUID(), Instant.now(), null, null);
    assertThat(named()).containsExactly(loadout, loadout);

    wiki.upsertBackfillItemWithinTransaction(
        wikiListing(), GameItemKind.GENERIC, UUID.randomUUID(), Instant.now(), null, null);
    assertThat(named()).as("nothing changed").hasSize(2);
  }

  @Test
  void aSourcelessUexRowTheWikiAdopts_isAnnounced() {
    itemIs("uex_item_id = ?, uex_deleted_at = now(), source_systems = 'UEX_ONLY'", uexId());

    wiki.upsertBackfillItemWithinTransaction(
        wikiListing(),
        GameItemKind.GENERIC,
        UUID.randomUUID(),
        Instant.now(),
        null,
        parts.otherShield);

    assertThat(named()).containsExactly(loadout);
  }

  @Test
  void aSourcelessItemUexListsAgain_isAnnounced_andOneThatLosesItsUexIdAsWell() {
    itemIs(
        "external_uuid = ?, uex_item_id = ?, uex_deleted_at = now(), scwiki_synced_at = now(),"
            + " scwiki_deleted_at = now()",
        gameUuid,
        uexId());

    uex.writeItemWithinTransaction(uexListing(), category(), Instant.now(), null);
    assertThat(named()).containsExactly(loadout);

    uex.releaseReassignedUexItemIdWithinTransaction(uexListing());
    assertThat(named()).containsExactly(loadout, loadout);
  }

  @Test
  void aLoadoutSavedBetweenTheAnnouncementAndTheCommit_isNamedAfterTheCommit() {
    AtomicReference<UUID> late = new AtomicReference<>();

    new TransactionTemplate(transactionManager)
        .executeWithoutResult(_ -> {
          observer.selectabilityChanged(Set.of(parts.otherShield));
          assertThat(named()).containsExactly(loadout);
          late.set(inItsOwnTransaction("Late"));
        });

    assertThat(named()).containsExactly(loadout, late.get());
  }

  private @NotNull UUID inItsOwnTransaction(@NotNull String name) {
    TransactionTemplate own = new TransactionTemplate(transactionManager);
    own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    AtomicReference<UUID> stored = new AtomicReference<>();
    own.executeWithoutResult(_ -> stored.set(withShield(name)));
    return stored.get();
  }

  private @NotNull UUID withShield(@NotNull String name) {
    UUID id = commands.create(member.getId(), ship, new LoadoutCreateRequest(name, null)).id();
    commands.saveEquipment(
        member.getId(),
        id,
        new LoadoutEquipmentRequest(
            0L, List.of(entry(SHIELD, parts.otherShield)), null, List.of()));
    return id;
  }

  /**
   * Sets columns of the item the loadout holds.
   *
   * @param columns the assignments
   * @param values their parameters
   */
  private void itemIs(@NotNull String columns, Object... values) {
    List<Object> parameters = new ArrayList<>(List.of(values));
    parameters.add(parts.otherShield);
    jdbc.update("UPDATE game_item SET " + columns + " WHERE id = ?", parameters.toArray());
  }

  /**
   * Finds the UEX category every item of the test is listed in, which stays in the database.
   *
   * @return the category
   */
  private @NotNull UexCategory category() {
    jdbc.update(
        "INSERT INTO uex_category (id, type, section, name, is_game_related, is_mining)"
            + " VALUES (?, 'item', 'Systems', 'Shields', TRUE, FALSE) ON CONFLICT DO NOTHING",
        UEX_CATEGORY);
    return entityManager.find(UexCategory.class, UEX_CATEGORY);
  }

  private int uexId() {
    return Math.floorMod(parts.otherShield.hashCode(), 1_000_000_000) + 100_000;
  }

  private @NotNull Set<UUID> everyOtherWikiItem() {
    Set<UUID> others =
        new HashSet<>(
            jdbc.queryForList(
                "SELECT external_uuid FROM game_item WHERE external_uuid IS NOT NULL"
                    + " AND external_uuid <> ?",
                UUID.class,
                gameUuid));
    others.add(UUID.randomUUID());
    return others;
  }

  private @NotNull ScWikiItemDto wikiListing() {
    return JSON.convertValue(
        Map.of("uuid", gameUuid.toString(), "name", itemName(), "slug", "listed"),
        ScWikiItemDto.class);
  }

  private @NotNull UexItemDto uexListing() {
    return JSON.convertValue(
        Map.of("id", uexId(), "name", itemName(), "uuid", gameUuid.toString()), UexItemDto.class);
  }

  private @NotNull String itemName() {
    return jdbc.queryForObject(
        "SELECT name FROM game_item WHERE id = ?", String.class, parts.otherShield);
  }

  private @NotNull List<UUID> named() {
    return events.stream(LoadoutStatusesChanged.class)
        .flatMap(event -> event.loadoutIds().stream())
        .toList();
  }
}
