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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/** The P4K import stores the tags of each item's attachment (REQ-P4K-102). */
@SpringBootTest
@Transactional
class P4kItemTagImportTest {

  /** A {@code player} laser cannon of the reduced fixture, with tags and required tags. */
  private static final UUID LASER_CANNON = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** The tags the fixture's laser cannon carries. */
  private static final List<String> CANNON_TAGS =
      List.of("VNCL", "LaserCannon", "flightReady", "weaponMountUsable");

  /** The tags the fixture's laser cannon requires. */
  private static final List<String> CANNON_REQUIRED_TAGS = List.of("VNCL_Scythe_Base");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemTagsRepository tagsRepository;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheTagsOfAListedItem_withTheirOrigin() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);

    GameItemTags stored = tags(LASER_CANNON).orElseThrow();
    assertThat(stored.getTags()).containsExactlyElementsOf(CANNON_TAGS);
    assertThat(stored.getRequiredTags()).containsExactlyElementsOf(CANNON_REQUIRED_TAGS);
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aSecondApply_replacesChangedTags_andTheirOrigin() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    ObjectNode changed = P4kTestCatalogues.reducedTree();
    ObjectNode attachment = P4kReducedRecords.attachment(changed, LASER_CANNON);
    cell(attachment, "tags").put("value", "VNCL flightReady");
    cell(attachment, "requiredTags").put("value", "").put("containsEncryptedSource", true);

    runs.apply(P4kTestCatalogues.bytes(changed), true);

    GameItemTags stored = tags(LASER_CANNON).orElseThrow();
    assertThat(stored.getTags()).containsExactly("VNCL", "flightReady");
    assertThat(stored.getRequiredTags()).isEmpty();
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aDefinitionThatStatesNoTags_keepsTheStoredOnes() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);
    ObjectNode absent = P4kTestCatalogues.reducedTree();
    cell(P4kReducedRecords.attachment(absent, LASER_CANNON), "tags")
        .put("state", "absent")
        .putNull("value");

    runs.apply(P4kTestCatalogues.bytes(absent), true);

    assertThat(tags(LASER_CANNON).orElseThrow().getTags()).containsExactlyElementsOf(CANNON_TAGS);
  }

  @Test
  void rowsPastTheMassGuard_areKept_andReported() {
    GameItem unlisted = saved("Krt Guarded Item");
    tagsRepository.save(new GameItemTags(unlisted.getId(), List.of("krt"), List.of(), null));
    byte[] catalogue = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(tagsRepository.findById(unlisted.getId())).isPresent();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change ->
            change.getChangeType() == P4kChangeType.SWEEP_SKIPPED
                && "itemTags".equals(change.getClassName()))
        .extracting(P4kImportChange::getFieldName)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD.name());
  }

  @Test
  void aCompleteItemKind_dropsTheTagsOfAnItemItNoLongerLists() {
    GameItem unlisted = saved("Krt Unlisted Tagged Item");
    tagsRepository.save(new GameItemTags(unlisted.getId(), List.of("krt"), List.of(), null));

    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true, true);

    assertThat(tagsRepository.findById(unlisted.getId())).isEmpty();
  }

  @Test
  void aPartialItemKind_keepsTheTagsOfAnItemItDoesNotList() {
    GameItem unlisted = saved("Krt Unlisted Tagged Item");
    tagsRepository.save(new GameItemTags(unlisted.getId(), List.of("krt"), List.of(), null));
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.partial(partial, P4kReducedRecords.ITEM_DEFINITIONS);

    runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(tagsRepository.findById(unlisted.getId())).isPresent();
    assertThat(tags(LASER_CANNON)).isPresent();
  }

  @Test
  void anItemMerge_movesTheTagsOntoASurvivorWithoutThem_andKeepsASurvivorsOwn() {
    GameItem retired = saved("Krt Retired Tagged Item");
    GameItem survivor = saved("Krt Surviving Tagged Item");
    GameItem holder = saved("Krt Holding Tagged Item");
    tagsRepository.save(new GameItemTags(retired.getId(), List.of("retired"), List.of(), null));
    tagsRepository.save(new GameItemTags(holder.getId(), List.of("holder"), List.of(), null));
    tagsRepository.flush();

    int moved = reassignments.itemTags(retired.getId(), survivor.getId());
    int kept = reassignments.itemTags(survivor.getId(), holder.getId());
    entityManager.clear();

    assertThat(moved).isEqualTo(1);
    assertThat(kept).isZero();
    assertThat(tagsRepository.findById(retired.getId())).isEmpty();
    assertThat(tagsRepository.findById(survivor.getId()).orElseThrow().getTags())
        .containsExactly("retired");
    assertThat(tagsRepository.findById(holder.getId()).orElseThrow().getTags())
        .containsExactly("holder");
  }

  @Test
  void aPreview_writesNoTags() {
    long before = tagsRepository.count();

    runs.preview(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE));

    assertThat(tagsRepository.count()).isEqualTo(before);
  }

  /**
   * Reads the stored tags of a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the row, if any
   */
  @NotNull
  private Optional<GameItemTags> tags(@NotNull UUID guid) {
    return tagsRepository.findById(gameItemRepository.findByP4kUuid(guid).orElseThrow().getId());
  }

  /**
   * Saves an item no catalogue lists.
   *
   * @param name the name
   * @return the saved item
   */
  @NotNull
  private GameItem saved(@NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    return gameItemRepository.save(item);
  }

  /**
   * Returns a sourced cell of an object.
   *
   * @param holder the object
   * @param field the cell's field
   * @return the cell, mutable
   */
  @NotNull
  private static ObjectNode cell(@NotNull ObjectNode holder, @NotNull String field) {
    return (ObjectNode) holder.get(field);
  }
}
