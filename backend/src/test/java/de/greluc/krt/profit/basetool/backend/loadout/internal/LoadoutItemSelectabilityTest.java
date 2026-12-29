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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemAdminService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemReconciliationService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewResolution;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * An item that starts or stops being offered outside an import names the loadouts that hold it and
 * refreshes their owners' pages (REQ-LXCH-003).
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutItemSelectabilityTest {

  @Autowired private GameItemAdminService admin;
  @Autowired private P4kReviewService reviews;
  @Autowired private ItemReconciliationService reconciliation;
  @Autowired private LoadoutItemSelectability observer;
  @Autowired private GameItemRepository items;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User ada;
  private UUID ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Selectable" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    ada = hangar.user("ada");
    ship = hangar.ship(ada, parts.type).getId();
  }

  @Test
  void anItemAnAdminHides_andOffersAgain_namesTheLoadoutsThatHoldIt() {
    User bob = hangar.user("bob");
    UUID his = loadout(bob, hangar.ship(bob, parts.type).getId(), "His", null, shield());
    UUID hers = loadout(ada, ship, "Hers", null, shield());
    loadout(ada, ship, "Other", parts.paint);
    clearInvocations(publisher);

    admin.setObtainable(parts.otherShield, false);

    assertThat(named()).containsExactlyInAnyOrder(his, hers);
    assertRefreshed(ada, 1);
    assertRefreshed(bob, 1);

    admin.setObtainable(parts.otherShield, true);

    assertThat(named()).containsExactlyInAnyOrder(his, hers, his, hers);
  }

  @Test
  void aChangeThatLeavesTheItemAsItWas_namesNothing() {
    loadout(ada, ship, "Escort", null, shield());
    parts.retire(parts.otherShield);
    entityManager.clear();
    clearInvocations(publisher);

    admin.setObtainable(parts.otherShield, false);
    admin.setObtainable(parts.shield, false);

    assertThat(named())
        .as("a retired item stays unavailable, and no one holds the other")
        .isEmpty();
    assertRefreshed(ada, 0);
  }

  @Test
  void aHiddenPaint_namesTheLoadoutThatWearsIt() {
    UUID painted = loadout(ada, ship, "Painted", parts.paint);

    admin.setObtainable(parts.paint, false);

    assertThat(named()).containsExactly(painted);
  }

  @Test
  void aLoadoutThatHoldsTheItemTwice_andAnotherChangedOne_isNamedOnce() {
    UUID loadout =
        loadout(
            ada,
            ship,
            "Twice",
            parts.paint,
            entry(NOSE, parts.otherTurret),
            entry("nose/left", parts.otherGun),
            entry("nose/right", parts.otherGun));

    observer.selectabilityChanged(Set.of(parts.otherGun, parts.paint));

    assertThat(named()).containsExactly(loadout);
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheLoadouts() throws Exception {
    loadout(ada, ship, "One", null, shield());
    long one =
        StatementCounter.preparedBy(() -> observer.selectabilityChanged(Set.of(parts.otherShield)));
    LoadoutFixtures.names(5).forEach(name -> loadout(ada, ship, name, null, shield()));

    assertThat(
            StatementCounter.preparedBy(
                () -> observer.selectabilityChanged(Set.of(parts.otherShield))))
        .isEqualTo(one);
  }

  @Test
  void anItemAReviewHides_namesItsLoadouts() {
    UUID loadout = loadout(ada, ship, "Escort", null, shield());
    UUID run = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,
          build_id, created_by, applied_at)
        VALUES (?, 'LIVE', 'branch', 'review', 1, 'id', ?, now())
        """,
        run,
        UUID.randomUUID());
    UUID review = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO p4k_review_case (id, kind, guid, reason, status, row_id, first_run_id,
          last_run_id)
        VALUES (?, 'ITEM', ?, 'GUID_CONFLICT', 'OPEN', ?, ?, ?)
        """,
        review,
        UUID.randomUUID(),
        parts.otherShield,
        run,
        run);

    reviews.resolve(review, P4kReviewResolution.HIDE, null, null, 0L, UUID.randomUUID());

    assertThat(named()).containsExactly(loadout);
  }

  @Test
  void aMergeThatGivesASourcelessItemASource_namesTheLoadoutsOfTheSurvivor() {
    UUID survivor = parts.item("Survivor", "Shield", 1);
    UUID loadout = loadout(ada, ship, "Escort", null, entry(SHIELD, survivor));
    entityManager.flush();
    String name = parts.twins(parts.otherShield, survivor);
    jdbc.update(
        "UPDATE game_item SET scwiki_synced_at = now(), scwiki_deleted_at = now() WHERE id = ?",
        survivor);
    entityManager.clear();

    assertThat(
            reconciliation.mergeExisting(
                items.findById(survivor).orElseThrow(),
                parts.otherShield,
                UUID.randomUUID(),
                new ItemReconciliationService.WikiIdentity(name, GameItemKind.GENERIC, null, null)))
        .isNotNull();

    assertThat(named()).containsExactly(loadout);
  }

  private @NotNull SlotEntryRequest shield() {
    return entry(SHIELD, parts.otherShield);
  }

  private @NotNull UUID loadout(
      @NotNull User owner,
      @NotNull UUID on,
      @NotNull String name,
      @Nullable UUID paint,
      SlotEntryRequest... entries) {
    UUID id = loadouts.create(owner.getId(), on, new LoadoutCreateRequest(name, null)).id();
    equipment.save(
        owner.getId(), id, new LoadoutEquipmentRequest(0L, List.of(entries), paint, List.of()));
    return id;
  }

  private void assertRefreshed(@NotNull User owner, int frames) {
    verify(publisher, frames == 0 ? never() : times(frames))
        .publishAfterCommit(
            eq(LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, owner.getId())), any());
  }

  private @NotNull List<UUID> named() {
    return events.stream(LoadoutStatusesChanged.class)
        .flatMap(event -> event.loadoutIds().stream())
        .toList();
  }
}
