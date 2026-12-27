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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportReport.ReviewFinding;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportResultDto.Counts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportResultDto.Sweep;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingReferences;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pledge dataset and the {@code shipStoreSlugs} bindings of a P4K run (REQ-P4K-087): what marks
 * a ship type as listed, with which stage and RSI identity, what goes to review, what a run
 * creates, what a complete dataset removes, when the mass guard holds the dataset part, and that a
 * preview reports the rows of its APPLY and writes nothing.
 */
@SpringBootTest
@Transactional
class P4kPledgeReconcilerIntegrationTest {

  private static final String TAG = "Pledge" + UUID.randomUUID().toString().substring(0, 8);

  /** The eight hex digits that make this class's names, slugs and codes unique. */
  private static final String HEX = TAG.substring("Pledge".length());

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  private static final String STORE_URL = "https://robertsspaceindustries.com/pledge/ships/maker/";

  private static final String IN_CONCEPT = "in-concept";

  private static final String IN_PRODUCTION = "in-production";

  @Autowired private P4kPledgeReconciler pledgeReconciler;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipTypeRsiIdentityRepository identityRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private int rsiIds = ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);

  @BeforeEach
  void setUp() {
    // The reconciler reads every ship type; a mark another class left would join these runs.
    jdbc.update(
        "UPDATE ship_type SET rsi_pledge_listed = FALSE, rsi_production_status = NULL"
            + " WHERE rsi_pledge_listed");
  }

  @Test
  void aSlugMatch_marksTheRowWithItsStage_andGivesItTheRsiIdentity() {
    ShipType row = row("Slugged");
    P4kShipStorePledge entry =
        entry(slug("Slugged").toUpperCase(Locale.ROOT), "Slugged store", "MISC", IN_PRODUCTION);
    P4kCatalogue catalogue = catalogue(List.of(entry), true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(mark(row)).isEqualTo(new Mark(true, "IN_PRODUCTION"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(row.getId()))
        .singleElement()
        .satisfies(identity -> {
          assertThat(identity.getRsiId()).isEqualTo(entry.rsiId());
          assertThat(identity.getSlug()).isEqualTo(entry.slug());
          assertThat(identity.getStoreName()).isEqualTo("Slugged store");
          assertThat(identity.getSource()).isEqualTo(RsiIdentitySource.PLEDGE_DATASET);
        });
    UUID guid = guid(entry);
    assertThat(reported(context))
        .containsExactly(
            changed(guid, "rsiIdentity", null, row.getName(), P4kPledgeMatchKey.SLUG),
            changed(guid, "rsiPledgeListed", "false", "true", P4kPledgeMatchKey.SLUG),
            changed(guid, "rsiProductionStatus", null, "IN_PRODUCTION", P4kPledgeMatchKey.SLUG));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 0, 0, 0));
    assertThat(counts(context)).extracting(Counts::matched, Counts::enriched).containsExactly(1, 1);
  }

  @Test
  void aSecondRunOfTheSameDataset_findsTheRowByItsRsiId_andChangesNothing() {
    ShipType row = row("Again");
    P4kCatalogue catalogue = catalogue(List.of(entry(slug("Again"), null, null, IN_CONCEPT)), true);
    pledgeReconciler.reconcile(catalogue, apply(catalogue, false));
    P4kImportContext second = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, second)).isFalse();

    assertThat(reported(second)).isEmpty();
    assertThat(mark(row)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(counts(second)).extracting(Counts::matched, Counts::enriched).containsExactly(1, 0);
  }

  @Test
  void twoEntriesOfOneRow_markItWithTheEarlierStage_andGiveItBothIdentities() {
    ShipType row = row("Twice");
    P4kShipStorePledge produced = entry(slug("Twice"), null, null, IN_PRODUCTION);
    P4kShipStorePledge concept =
        entry(slug("Twice").toUpperCase(Locale.ROOT), null, null, IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(produced, concept), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(mark(row)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(row.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(produced.rsiId(), concept.rsiId());
    assertThat(counts(context)).extracting(Counts::matched, Counts::review).containsExactly(1, 0);
  }

  @Test
  void aNameOnlyEntryBesideAnIdentifiedOne_goesToReview_andTheRowStandsForTheOther() {
    ShipType row = row("Named");
    P4kShipStorePledge bySlug = entry(slug("Named"), null, null, IN_CONCEPT);
    P4kShipStorePledge byName = entry(null, row.getName(), null, IN_PRODUCTION);
    P4kCatalogue catalogue = catalogue(List.of(bySlug, byName), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactly(finding(byName, P4kReviewReason.PLEDGE_AMBIGUOUS, row));
    assertThat(mark(row)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(row.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(bySlug.rsiId());
  }

  @Test
  void aRowHoldingAPlayableShipsGuid_goesToReview_andLosesItsMark() {
    UUID playableGuid = UUID.randomUUID();
    UUID aiGuid = UUID.randomUUID();
    ShipType playable = row("Playable", row -> row.setP4kUuid(playableGuid));
    ShipType ai = row("Ai", row -> row.setP4kUuid(aiGuid));
    ShipType kept = row("Kept");
    ShipType alsoKept = row("AlsoKept");
    mark(RsiProductionStatus.IN_CONCEPT, playable, kept, alsoKept);
    P4kShipStorePledge playableEntry = entry(slug("Playable"), null, null, IN_CONCEPT);
    P4kCatalogue catalogue =
        catalogue(
            List.of(ship(playableGuid, "player"), ship(aiGuid, "ai")),
            List.of(),
            dataset(
                List.of(
                    playableEntry,
                    entry(slug("Ai"), null, null, IN_CONCEPT),
                    entry(slug("Kept"), null, null, IN_CONCEPT),
                    entry(slug("AlsoKept"), null, null, IN_CONCEPT))),
            true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(context.getReport().reviews())
        .containsExactly(finding(playableEntry, P4kReviewReason.PLEDGE_PLAYABLE_SHIP, playable));
    assertThat(mark(playable)).isEqualTo(new Mark(false, null));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(playable.getId())).isEmpty();
    assertThat(mark(ai)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(kept)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(pledgeRows(context))
        .filteredOn(change -> playable.getName().equals(change.getNameEn()))
        .extracting(
            P4kImportChange::getChangeType,
            P4kImportChange::getFieldName,
            P4kImportChange::getOldValue,
            P4kImportChange::getNewValue)
        .containsExactly(tuple(P4kChangeType.CHANGED, "rsiPledgeListed", "true", "false"));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 3, 1, 0));
  }

  @Test
  void aRetiredRow_goesToReview_andStaysUnmarked() {
    ShipType deleted = row("Deleted", row -> row.setP4kDeletedAt(NOW));
    ShipType hidden = row("Hidden", row -> row.setP4kHiddenAt(NOW));
    P4kShipStorePledge deletedEntry = entry(slug("Deleted"), null, null, IN_CONCEPT);
    P4kShipStorePledge hiddenEntry = entry(slug("Hidden"), null, null, IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(deletedEntry, hiddenEntry), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactlyInAnyOrder(
            finding(deletedEntry, P4kReviewReason.PLEDGE_RETIRED_ROW, deleted),
            finding(hiddenEntry, P4kReviewReason.PLEDGE_RETIRED_ROW, hidden));
    assertThat(mark(deleted)).isEqualTo(new Mark(false, null));
    assertThat(mark(hidden)).isEqualTo(new Mark(false, null));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(deleted.getId())).isEmpty();
  }

  @Test
  void twoRowsOfOneShortName_goToReviewAsAmbiguous_andNeitherIsMarked() {
    Manufacturer maker = manufacturer(TAG, "A" + HEX.substring(0, 6));
    String word = "Glider" + HEX;
    ShipType branded = row(word, row -> row.setManufacturer(maker));
    ShipType plain = row("Plain", row -> row.setName(word));
    P4kShipStorePledge entry = entry(null, word, null, IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(entry), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactly(finding(entry, P4kReviewReason.PLEDGE_AMBIGUOUS, null));
    assertThat(mark(branded)).isEqualTo(new Mark(false, null));
    assertThat(mark(plain)).isEqualTo(new Mark(false, null));
  }

  @Test
  void aCompleteDataset_keepsTheMarkOfARowItsReviewCasesName() {
    ShipType stays = row("Stays");
    ShipTypeRsiIdentity staysIdentity = identity(stays);
    ShipType named = row("Twice");
    mark(RsiProductionStatus.IN_CONCEPT, stays, named);
    P4kShipStorePledge first = entry(null, named.getName(), null, IN_CONCEPT);
    P4kShipStorePledge second = entry(null, named.getName(), null, IN_PRODUCTION);
    P4kCatalogue catalogue =
        catalogue(List.of(byRsiId(staysIdentity, IN_CONCEPT), first, second), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactlyInAnyOrder(
            finding(first, P4kReviewReason.PLEDGE_AMBIGUOUS, named),
            finding(second, P4kReviewReason.PLEDGE_AMBIGUOUS, named));
    assertThat(mark(named)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 2, 0, 0));
  }

  @Test
  void aCompleteDataset_keepsTheMarksOfTheRowsAnAmbiguousEntryFinds() {
    Manufacturer maker = manufacturer(TAG, "B" + HEX.substring(0, 6));
    String word = "Skiff" + HEX;
    ShipType stays = row("Stays");
    ShipTypeRsiIdentity staysIdentity = identity(stays);
    ShipType branded = row(word, row -> row.setManufacturer(maker));
    ShipType plain = row("Plain", row -> row.setName(word));
    mark(RsiProductionStatus.IN_CONCEPT, stays, branded, plain);
    P4kShipStorePledge ambiguous = entry(null, word, null, IN_CONCEPT);
    P4kCatalogue catalogue =
        catalogue(List.of(byRsiId(staysIdentity, IN_CONCEPT), ambiguous), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactly(finding(ambiguous, P4kReviewReason.PLEDGE_AMBIGUOUS, null));
    assertThat(mark(branded)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(plain)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 3, 0, 0));
  }

  @Test
  void aCreatableEntry_createsItsTypeMarked_underTheManufacturerOfItsCode() {
    String code = "Q" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    Manufacturer maker = manufacturer(TAG + " Yards", code);
    String name = TAG + " Newcomer";
    P4kShipStorePledge entry =
        entry(slug("Newcomer"), name, " " + code.toLowerCase(Locale.ROOT) + " ", IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(entry), true);
    P4kImportContext context = apply(catalogue, true);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    ShipType created = shipTypeRepository.findByNameIgnoreCase(name).orElseThrow();
    assertThat(created.isRsiPledgeCreated()).isTrue();
    assertThat(created.getSourceSystems()).isEqualTo(GameItemSourceSystem.P4K);
    assertThat(created.getManufacturer()).isNotNull();
    assertThat(created.getManufacturer().getId()).isEqualTo(maker.getId());
    assertThat(mark(created)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(created.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId, ShipTypeRsiIdentity::getSource)
        .containsExactly(tuple(entry.rsiId(), RsiIdentitySource.PLEDGE_DATASET));
    assertThat(pledgeRows(context))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.ADDED)
        .extracting(P4kImportChange::getGuid, P4kImportChange::getNameEn)
        .containsExactly(tuple(guid(entry), name));
    assertThat(counts(context).created()).isEqualTo(1);
  }

  @Test
  void anUnknownOrSharedCode_orASecondEntryOfOneName_isNotCreatable() {
    String code = "Q" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    String shared = "D" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    manufacturer(TAG + " Yards", code);
    manufacturer(TAG + " Works", shared);
    manufacturer(TAG + " Forge", shared);
    P4kShipStorePledge unknownCode =
        entry(slug("Unknown"), TAG + " Unknown", "Z" + HEX.substring(0, 6), IN_CONCEPT);
    P4kShipStorePledge sharedCode = entry(slug("Shared"), TAG + " Shared", shared, IN_CONCEPT);
    P4kShipStorePledge first = entry(slug("Pair"), TAG + " Pair", code, IN_CONCEPT);
    P4kShipStorePledge second = entry(slug("Pair") + "-two", TAG + " pair ", code, IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(unknownCode, sharedCode, first, second), true);
    P4kImportContext context = apply(catalogue, true);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(context.getReport().reviews())
        .containsExactlyInAnyOrder(
            finding(unknownCode, P4kReviewReason.PLEDGE_NOT_CREATABLE, null),
            finding(sharedCode, P4kReviewReason.PLEDGE_NOT_CREATABLE, null),
            finding(second, P4kReviewReason.PLEDGE_NOT_CREATABLE, null));
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Unknown")).isEmpty();
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Shared")).isEmpty();
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Pair")).isPresent();
    assertThat(counts(context)).extracting(Counts::created, Counts::review).containsExactly(1, 3);
  }

  @Test
  void withoutCreateItemsAndShips_anUnmatchedEntryIsOnlyReported() {
    String code = "Q" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    manufacturer(TAG + " Yards", code);
    P4kShipStorePledge absent = entry(slug("Absent"), TAG + " Absent", code, IN_CONCEPT);
    P4kShipStorePledge withoutId =
        new P4kShipStorePledge(null, slug("NoId"), TAG + " NoId", code, IN_CONCEPT);
    P4kCatalogue catalogue = catalogue(List.of(absent, withoutId), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(reported(context))
        .containsExactlyInAnyOrder(
            new Reported(P4kChangeType.UNMATCHED, guid(absent), null, null, null, null),
            new Reported(P4kChangeType.UNMATCHED, null, null, null, null, null));
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Absent")).isEmpty();
    assertThat(counts(context))
        .extracting(Counts::unmatched, Counts::created)
        .containsExactly(2, 0);
  }

  @Test
  void anUnknownProductionStatus_isReported_andTheRowIsMarkedWithoutStage() {
    ShipType row = row("Unstaged");
    P4kShipStorePledge entry = entry(slug("Unstaged"), null, null, "in-flight-test");
    P4kCatalogue catalogue = catalogue(List.of(entry), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    UUID guid = guid(entry);
    assertThat(reported(context))
        .containsExactly(
            new Reported(
                P4kChangeType.UNKNOWN_VALUE,
                guid,
                "productionStatus",
                null,
                "in-flight-test",
                null),
            changed(guid, "rsiIdentity", null, row.getName(), P4kPledgeMatchKey.SLUG),
            changed(guid, "rsiPledgeListed", "false", "true", P4kPledgeMatchKey.SLUG));
    assertThat(mark(row)).isEqualTo(new Mark(true, null));
    assertThat(counts(context).unknownValues()).isEqualTo(1);
  }

  @Test
  void aCompleteDatasetWithoutAMarkedRow_removesItsMark_andKeepsItsIdentity() {
    ShipType staysA = row("StaysA");
    ShipType staysB = row("StaysB");
    ShipType leaving = row("Leaving");
    ShipTypeRsiIdentity identityA = identity(staysA);
    ShipTypeRsiIdentity identityB = identity(staysB);
    ShipTypeRsiIdentity leavingIdentity = identity(leaving);
    mark(RsiProductionStatus.IN_CONCEPT, staysA, staysB, leaving);
    P4kCatalogue catalogue =
        catalogue(List.of(byRsiId(identityA, IN_CONCEPT), byRsiId(identityB, IN_CONCEPT)), true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(mark(leaving)).isEqualTo(new Mark(false, null));
    assertThat(mark(staysA)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(leaving.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(leavingIdentity.getRsiId());
    assertThat(reported(context))
        .containsExactly(
            changed(
                P4kShipStorePledge.keyGuid(leavingIdentity.getRsiId()),
                "rsiPledgeListed",
                "true",
                "false",
                null));
    assertThat(pledgeRows(context))
        .singleElement()
        .satisfies(change -> assertThat(change.getNameEn()).isEqualTo(leaving.getName()));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 3, 1, 0));
  }

  @Test
  void aPartialDataset_keepsTheMarksOfTheRowsItDoesNotList() {
    ShipType staysA = row("StaysA");
    ShipType staysB = row("StaysB");
    ShipType unlisted = row("Unlisted");
    ShipTypeRsiIdentity identityA = identity(staysA);
    ShipTypeRsiIdentity identityB = identity(staysB);
    identity(unlisted);
    mark(RsiProductionStatus.IN_CONCEPT, staysA, staysB, unlisted);
    P4kCatalogue catalogue =
        catalogue(List.of(byRsiId(identityA, IN_CONCEPT), byRsiId(identityB, IN_CONCEPT)), false);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(mark(unlisted)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(reported(context)).isEmpty();
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SKIPPED_PARTIAL, 3, 0, 0));
  }

  @Test
  void aCreatedTypeNoOtherSourceLists_vanishes_andOneAnotherSourceListsOnlyLosesItsMark() {
    List<ShipType> staying = new ArrayList<>();
    List<P4kShipStorePledge> entries = new ArrayList<>();
    for (String name : List.of("StaysA", "StaysB", "StaysC", "StaysD")) {
      ShipType row = row(name);
      staying.add(row);
      entries.add(byRsiId(identity(row), IN_CONCEPT));
    }
    ShipType orphan = row("Orphan", row -> row.setRsiPledgeCreated(true));
    ShipType uex =
        row(
            "Uex",
            row -> {
              row.setRsiPledgeCreated(true);
              row.setUexVehicleId(
                  ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000));
            });
    ShipType wiki =
        row(
            "Wiki",
            row -> {
              row.setRsiPledgeCreated(true);
              row.setScwikiSyncedAt(NOW);
            });
    ShipType flown =
        row(
            "Flown",
            row -> {
              row.setRsiPledgeCreated(true);
              row.setP4kUuid(UUID.randomUUID());
            });
    ShipTypeRsiIdentity orphanIdentity = identity(orphan);
    identity(uex);
    identity(wiki);
    identity(flown);
    List<ShipType> marked = new ArrayList<>(staying);
    marked.addAll(List.of(orphan, uex, wiki, flown));
    mark(RsiProductionStatus.IN_CONCEPT, marked.toArray(ShipType[]::new));
    P4kCatalogue catalogue = catalogue(entries, true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(pledgeRows(context))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.VANISHED)
        .extracting(P4kImportChange::getGuid, P4kImportChange::getNameEn)
        .containsExactly(
            tuple(P4kShipStorePledge.keyGuid(orphanIdentity.getRsiId()), orphan.getName()));
    assertThat(pledgeRows(context))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.CHANGED)
        .extracting(P4kImportChange::getNameEn)
        .containsExactlyInAnyOrder(uex.getName(), wiki.getName(), flown.getName());
    assertThat(Stream.of(orphan, uex, wiki, flown).map(this::mark))
        .containsOnly(new Mark(false, null));
    assertThat(shipTypeRepository.findById(orphan.getId())).isPresent();
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 8, 4, 1));
  }

  @Test
  void aRunRemovingMoreThanHalfOfTheMarks_isHeldWhole() {
    ShipType markedA = row("MarkedA");
    ShipType markedB = row("MarkedB");
    identity(markedA);
    identity(markedB);
    mark(RsiProductionStatus.IN_CONCEPT, markedA, markedB);
    ShipType fresh = row("Fresh");
    P4kCatalogue catalogue =
        catalogue(List.of(entry(slug("Fresh"), null, null, IN_PRODUCTION)), true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(mark(markedA)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(markedB)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(fresh)).isEqualTo(new Mark(false, null));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(fresh.getId())).isEmpty();
    assertThat(reported(context)).isEmpty();
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SKIPPED_MASS_GUARD, 2, 2, 0));
  }

  @Test
  void theOverride_appliesAHeldRun_andTellsThatItWasNeeded() {
    ShipType markedA = row("MarkedA");
    ShipType markedB = row("MarkedB");
    identity(markedA);
    identity(markedB);
    mark(RsiProductionStatus.IN_CONCEPT, markedA, markedB);
    ShipType fresh = row("Fresh");
    P4kCatalogue catalogue =
        catalogue(List.of(entry(slug("Fresh"), null, null, IN_PRODUCTION)), true);
    P4kImportContext context = apply(catalogue, false);
    context.setMassGuard(
        new P4kMassGuard(
            Map.of(), Map.of(), Map.of(new P4kMassGuard.Guarded(P4kKind.SHIP_PLEDGE, null), 2)));

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isTrue();

    assertThat(mark(markedA)).isEqualTo(new Mark(false, null));
    assertThat(mark(markedB)).isEqualTo(new Mark(false, null));
    assertThat(mark(fresh)).isEqualTo(new Mark(true, "IN_PRODUCTION"));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 2, 2, 0));
  }

  @Test
  void newlyMarkingMoreThanFiveTypesHoldingAGuid_isHeld() {
    List<ShipType> rows = guidRows(P4kPledgeReconciler.MASS_GUARD_NEW_MARKS + 1);
    P4kCatalogue catalogue = catalogue(slugEntries(rows), true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(rows.stream().map(this::mark)).containsOnly(new Mark(false, null));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SKIPPED_MASS_GUARD, 0, 0, 0));
  }

  @Test
  void newlyMarkingFiveTypesHoldingAGuid_applies() {
    List<ShipType> rows = guidRows(P4kPledgeReconciler.MASS_GUARD_NEW_MARKS);
    P4kCatalogue catalogue = catalogue(slugEntries(rows), true);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(rows.stream().map(this::mark)).containsOnly(new Mark(true, "IN_CONCEPT"));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SWEPT, 0, 0, 0));
  }

  @Test
  void anActiveBinding_givesTheRowOfItsGuidTheIdentity_movingItFromAnotherRow() {
    UUID guid = UUID.randomUUID();
    UUID freshGuid = UUID.randomUUID();
    ShipType bound = row("Bound", row -> row.setP4kUuid(guid));
    ShipType freshlyBound = row("FreshlyBound", row -> row.setP4kUuid(freshGuid));
    ShipType former = row("Former");
    ShipTypeRsiIdentity moved = identity(former);
    int freshRsiId = nextRsiId();
    P4kCatalogue catalogue =
        catalogue(
            List.of(),
            List.of(binding(moved.getRsiId(), guid, false), binding(freshRsiId, freshGuid, false)),
            P4kShipStorePledges.ABSENT,
            false);
    P4kImportContext context = apply(catalogue, false);

    assertThat(pledgeReconciler.reconcile(catalogue, context)).isFalse();

    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(bound.getId()))
        .singleElement()
        .satisfies(identity -> {
          assertThat(identity.getRsiId()).isEqualTo(moved.getRsiId());
          assertThat(identity.getSource()).isEqualTo(RsiIdentitySource.STORE_SLUGS);
          assertThat(identity.getSlug()).isEqualTo("slug-" + moved.getRsiId());
          assertThat(identity.getStoreName()).isEqualTo("Store " + moved.getRsiId());
        });
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(former.getId())).isEmpty();
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(freshlyBound.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(freshRsiId);
    assertThat(reported(context))
        .containsExactly(
            changed(
                P4kShipStorePledge.keyGuid(moved.getRsiId()),
                "rsiIdentity",
                former.getName(),
                bound.getName(),
                null),
            changed(
                P4kShipStorePledge.keyGuid(freshRsiId),
                "rsiIdentity",
                null,
                freshlyBound.getName(),
                null));
    assertThat(mark(bound)).isEqualTo(new Mark(false, null));
    assertThat(sweep(context)).isEqualTo(sweep(P4kSweepOutcome.SKIPPED_EMPTY, 0, 0, 0));
  }

  @Test
  void aRetiredBinding_orOneOfAGuidNoRowHolds_writesNothing() {
    UUID guid = UUID.randomUUID();
    ShipType bound = row("Bound", row -> row.setP4kUuid(guid));
    ShipType former = row("Former");
    ShipTypeRsiIdentity kept = identity(former);
    P4kCatalogue catalogue =
        catalogue(
            List.of(),
            List.of(
                binding(kept.getRsiId(), guid, true),
                binding(nextRsiId(), UUID.randomUUID(), false)),
            P4kShipStorePledges.ABSENT,
            false);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(former.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(kept.getRsiId());
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(bound.getId())).isEmpty();
    assertThat(reported(context)).isEmpty();
  }

  @Test
  void aBoundIdentity_keepsItsSource_whenTheDatasetMarksItsRow() {
    UUID guid = UUID.randomUUID();
    ShipType bound = row("Bound", row -> row.setP4kUuid(guid));
    int rsiId = nextRsiId();
    P4kShipStorePledge entry =
        new P4kShipStorePledge(rsiId, slug("Elsewhere"), TAG + " Elsewhere", "MISC", IN_CONCEPT);
    P4kCatalogue catalogue =
        catalogue(List.of(), List.of(binding(rsiId, guid, false)), dataset(List.of(entry)), true);
    P4kImportContext context = apply(catalogue, false);

    pledgeReconciler.reconcile(catalogue, context);

    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(bound.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId, ShipTypeRsiIdentity::getSource)
        .containsExactly(tuple(rsiId, RsiIdentitySource.STORE_SLUGS));
    assertThat(mark(bound)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    UUID key = P4kShipStorePledge.keyGuid(rsiId);
    assertThat(reported(context))
        .containsExactly(
            changed(key, "rsiIdentity", null, bound.getName(), null),
            changed(key, "rsiPledgeListed", "false", "true", P4kPledgeMatchKey.RSI_ID),
            changed(key, "rsiProductionStatus", null, "IN_CONCEPT", P4kPledgeMatchKey.RSI_ID));
  }

  @Test
  void aPreview_reportsWhatItsApplyReports_andWritesNothing() {
    ShipType fresh = row("Fresh");
    ShipType restaged = row("Restaged");
    ShipType kept = row("Kept");
    ShipType leaving = row("Leaving");
    ShipTypeRsiIdentity restagedIdentity = identity(restaged);
    ShipTypeRsiIdentity keptIdentity = identity(kept);
    identity(leaving);
    mark(RsiProductionStatus.IN_PRODUCTION, restaged, kept, leaving);
    UUID guid = UUID.randomUUID();
    ShipType bound = row("Bound", row -> row.setP4kUuid(guid));
    ShipType former = row("Former");
    ShipTypeRsiIdentity moved = identity(former);
    ShipType named = row("Named");
    P4kCatalogue catalogue =
        catalogue(
            List.of(),
            List.of(binding(moved.getRsiId(), guid, false)),
            dataset(
                List.of(
                    entry(slug("Fresh"), null, null, IN_CONCEPT),
                    byRsiId(restagedIdentity, IN_CONCEPT),
                    byRsiId(keptIdentity, IN_PRODUCTION),
                    entry(slug("Named"), null, null, IN_CONCEPT),
                    entry(null, named.getName(), null, "in-flight-test"),
                    entry(slug("Nowhere"), TAG + " Nowhere", null, IN_CONCEPT))),
            true);
    P4kImportContext preview = preview(catalogue);

    assertThat(pledgeReconciler.reconcile(catalogue, preview)).isFalse();

    assertThat(mark(fresh)).isEqualTo(new Mark(false, null));
    assertThat(mark(restaged)).isEqualTo(new Mark(true, "IN_PRODUCTION"));
    assertThat(mark(leaving)).isEqualTo(new Mark(true, "IN_PRODUCTION"));
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(fresh.getId())).isEmpty();
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(bound.getId())).isEmpty();
    assertThat(identityRepository.findByShipTypeIdOrderByRsiId(former.getId()))
        .extracting(ShipTypeRsiIdentity::getRsiId)
        .containsExactly(moved.getRsiId());
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Nowhere")).isEmpty();
    P4kImportContext applied = apply(catalogue, true);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(reported(preview)).isEqualTo(reported(applied)).isNotEmpty();
    assertThat(preview.getReport().reviews()).isEqualTo(applied.getReport().reviews());
    assertThat(counts(preview)).isEqualTo(counts(applied));
    assertThat(sweep(preview)).isEqualTo(sweep(applied));
    assertThat(mark(fresh)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(restaged)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(mark(leaving)).isEqualTo(new Mark(false, null));
  }

  @Test
  void aPreviewOfARunThatGivesARowItsGuid_reportsWhatItsApplyReports() {
    UUID guid = UUID.randomUUID();
    ShipType stamped = row("Stamped");
    ShipType former = row("Former");
    ShipTypeRsiIdentity moved = identity(former);
    P4kShipDto record = ship(guid, "player");
    P4kCatalogue catalogue =
        catalogue(
            List.of(record),
            List.of(binding(moved.getRsiId(), guid, false)),
            dataset(List.of(entry(slug("Stamped"), null, null, IN_CONCEPT))),
            true);
    P4kImportContext preview = preview(catalogue);
    preview.stamp(P4kKind.SHIP, record, stamped, guid);

    pledgeReconciler.reconcile(catalogue, preview);

    P4kImportContext applied = applyOfAStoredRun(catalogue);
    applied.stamp(P4kKind.SHIP, record, stamped, guid);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(applied.getReport().reviews())
        .extracting(ReviewFinding::reason)
        .containsExactly(P4kReviewReason.PLEDGE_PLAYABLE_SHIP);
    assertThat(preview.getReport().reviews()).isEqualTo(applied.getReport().reviews());
    assertThat(reported(preview)).isEqualTo(reported(applied)).isNotEmpty();
    assertThat(counts(preview)).isEqualTo(counts(applied));
  }

  @Test
  void aPreviewOfARunThatCreatesTheShip_reportsWhatItsApplyReports() {
    UUID guid = UUID.randomUUID();
    P4kShipDto record = ship(guid, "special");
    int rsiId = nextRsiId();
    P4kShipStorePledge entry =
        new P4kShipStorePledge(rsiId, "slug-" + rsiId, "Store " + rsiId, null, IN_CONCEPT);
    P4kCatalogue catalogue =
        catalogue(
            List.of(record), List.of(binding(rsiId, guid, false)), dataset(List.of(entry)), true);
    P4kImportContext preview = preview(catalogue);
    preview.stamp(P4kKind.SHIP, record, newShip("Created"), guid);

    pledgeReconciler.reconcile(catalogue, preview);

    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " Created")).isEmpty();
    P4kImportContext applied = applyOfAStoredRun(catalogue);
    ShipType created = newShip("Created");
    applied.stamp(P4kKind.SHIP, record, created, guid);
    shipTypeRepository.saveAndFlush(created);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(mark(created)).isEqualTo(new Mark(true, "IN_CONCEPT"));
    assertThat(reported(preview)).isEqualTo(reported(applied)).hasSize(3);
    assertThat(counts(preview)).isEqualTo(counts(applied));
    assertThat(sweep(preview)).isEqualTo(sweep(applied));
  }

  @Test
  void aPreviewOfARunThatCreatesTheManufacturer_reportsWhatItsApplyReports() {
    String code = "R" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    P4kCatalogue catalogue =
        catalogue(List.of(entry(slug("First"), TAG + " First", code, IN_CONCEPT)), true);
    P4kImportContext preview = preview(catalogue);
    Manufacturer unsaved = new Manufacturer();
    unsaved.setName(TAG + " Newcomers");
    unsaved.setAbbreviation(code);
    preview.stamp(P4kKind.MANUFACTURER, ship(UUID.randomUUID(), "ai"), unsaved, UUID.randomUUID());
    preview.manufacturerRows().add(unsaved);

    pledgeReconciler.reconcile(catalogue, preview);

    manufacturer(TAG + " Newcomers", code);
    P4kImportContext applied = apply(catalogue, true);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(shipTypeRepository.findByNameIgnoreCase(TAG + " First")).isPresent();
    assertThat(reported(preview)).isEqualTo(reported(applied));
    assertThat(preview.getReport().reviews()).isEmpty();
    assertThat(counts(preview)).isEqualTo(counts(applied));
  }

  @Test
  void aPreviewOfARunThatRenamesOrRetiresARow_reportsWhatItsApplyReports() {
    ShipType renamed = row("Before");
    ShipType retired = row("Retired");
    String after = TAG + " After";
    P4kCatalogue catalogue =
        catalogue(
            List.of(
                entry(null, after, null, IN_CONCEPT),
                entry(slug("Retired"), null, null, IN_CONCEPT)),
            true);
    P4kImportContext preview = preview(catalogue);
    preview.writeKey(P4kKind.SHIP, renamed, P4kRowKey.NAME, after);
    preview.retire(P4kKind.SHIP, retired.getId());

    pledgeReconciler.reconcile(catalogue, preview);

    P4kImportContext applied = apply(catalogue, true);
    renamed.setName(after);
    applied.retire(P4kKind.SHIP, retired.getId());
    retired.setP4kHiddenAt(NOW);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(applied.getReport().reviews())
        .extracting(ReviewFinding::reason)
        .containsExactly(P4kReviewReason.PLEDGE_RETIRED_ROW);
    assertThat(preview.getReport().reviews()).isEqualTo(applied.getReport().reviews());
    assertThat(reported(preview)).isEqualTo(reported(applied)).isNotEmpty();
    assertThat(counts(preview)).isEqualTo(counts(applied));
  }

  @Test
  void aPreviewOfACreation_reportsWhatItsApplyReports_andCreatesNothing() {
    String code = "Q" + HEX.substring(0, 6).toUpperCase(Locale.ROOT);
    manufacturer(TAG + " Yards", code);
    String name = TAG + " Previewed";
    P4kCatalogue catalogue =
        catalogue(List.of(entry(slug("Previewed"), name, code, IN_CONCEPT)), true);
    P4kImportContext preview = preview(catalogue);

    pledgeReconciler.reconcile(catalogue, preview);

    assertThat(shipTypeRepository.findByNameIgnoreCase(name)).isEmpty();
    P4kImportContext applied = apply(catalogue, true);
    pledgeReconciler.reconcile(catalogue, applied);
    assertThat(shipTypeRepository.findByNameIgnoreCase(name)).isPresent();
    assertThat(reported(preview)).isEqualTo(reported(applied));
    assertThat(counts(preview)).isEqualTo(counts(applied));
  }

  /**
   * A ship type's pledge columns as the database holds them.
   *
   * @param listed {@code rsi_pledge_listed}
   * @param stage {@code rsi_production_status}
   */
  private record Mark(boolean listed, @Nullable String stage) {}

  /**
   * A pledge report row without its position and names.
   *
   * @param type the change type
   * @param guid the entry's key GUID
   * @param field the field written
   * @param oldValue the value before
   * @param newValue the value written
   * @param key the key that found the row
   */
  private record Reported(
      @NotNull P4kChangeType type,
      @Nullable UUID guid,
      @Nullable String field,
      @Nullable String oldValue,
      @Nullable String newValue,
      @Nullable P4kPledgeMatchKey key) {}

  @NotNull
  private static Reported changed(
      @NotNull UUID guid,
      @NotNull String field,
      @Nullable String oldValue,
      @Nullable String newValue,
      @Nullable P4kPledgeMatchKey key) {
    return new Reported(P4kChangeType.CHANGED, guid, field, oldValue, newValue, key);
  }

  @NotNull
  private Mark mark(@NotNull ShipType row) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT rsi_pledge_listed, rsi_production_status FROM ship_type WHERE id = ?",
        (rs, _) -> new Mark(rs.getBoolean(1), rs.getString(2)),
        row.getId());
  }

  /**
   * Marks rows as listed, then detaches every entity so the next run reads the marks.
   *
   * @param stage the stage
   * @param rows the rows
   */
  private void mark(@NotNull RsiProductionStatus stage, @NotNull ShipType... rows) {
    shipTypeRepository.changeRsiPledge(Stream.of(rows).map(ShipType::getId).toList(), true, stage);
    entityManager.flush();
    entityManager.clear();
  }

  @NotNull
  private ShipType row(@NotNull String name) {
    return row(name, _ -> {});
  }

  /**
   * Saves a ship type named after this class whose UEX store URL ends in {@link #slug(String)}.
   *
   * @param name the name after the tag, also the slug's last part
   * @param setup changes before the save
   * @return the saved row
   */
  @NotNull
  private ShipType row(@NotNull String name, @NotNull Consumer<ShipType> setup) {
    ShipType row = new ShipType();
    row.setName(TAG + " " + name);
    row.setUrlStore(STORE_URL + slug(name));
    setup.accept(row);
    return shipTypeRepository.saveAndFlush(row);
  }

  /**
   * Builds a ship type named after this class as a run creates it.
   *
   * @param name the name after the tag
   * @return the unsaved row
   */
  @NotNull
  private static ShipType newShip(@NotNull String name) {
    ShipType row = new ShipType();
    row.setName(TAG + " " + name);
    row.setSourceSystems(GameItemSourceSystem.P4K);
    return row;
  }

  @NotNull
  private List<ShipType> guidRows(int count) {
    List<ShipType> rows = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      rows.add(row("Guid" + i, row -> row.setP4kUuid(UUID.randomUUID())));
    }
    return rows;
  }

  @NotNull
  private List<P4kShipStorePledge> slugEntries(@NotNull List<ShipType> rows) {
    return rows.stream()
        .map(row -> entry(slug(row.getName().substring(TAG.length() + 1)), null, null, IN_CONCEPT))
        .toList();
  }

  @NotNull
  private static String slug(@NotNull String name) {
    return TAG + "-" + name;
  }

  @NotNull
  private ShipTypeRsiIdentity identity(@NotNull ShipType row) {
    ShipTypeRsiIdentity identity = new ShipTypeRsiIdentity();
    int rsiId = nextRsiId();
    identity.setRsiId(rsiId);
    identity.setShipTypeId(row.getId());
    identity.setSlug("slug-" + rsiId);
    identity.setStoreName("Store " + rsiId);
    identity.setSource(RsiIdentitySource.PLEDGE_DATASET);
    return identityRepository.saveAndFlush(identity);
  }

  @NotNull
  private Manufacturer manufacturer(@NotNull String name, @NotNull String abbreviation) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName(name);
    manufacturer.setAbbreviation(abbreviation);
    return manufacturerRepository.saveAndFlush(manufacturer);
  }

  private int nextRsiId() {
    return rsiIds++;
  }

  @NotNull
  private P4kShipStorePledge entry(
      @Nullable String slug,
      @Nullable String storeName,
      @Nullable String code,
      @Nullable String status) {
    return new P4kShipStorePledge(nextRsiId(), slug, storeName, code, status);
  }

  @NotNull
  private static P4kShipStorePledge byRsiId(
      @NotNull ShipTypeRsiIdentity identity, @NotNull String status) {
    return new P4kShipStorePledge(
        identity.getRsiId(), identity.getSlug(), identity.getStoreName(), null, status);
  }

  @NotNull
  private static P4kShipStoreSlug binding(int rsiId, @NotNull UUID guid, boolean retired) {
    return new P4kShipStoreSlug(
        rsiId, "slug-" + rsiId, "Store " + rsiId, guid.toString(), retired, Map.of());
  }

  @NotNull
  private static P4kShipDto ship(@NotNull UUID guid, @NotNull String playability) {
    return P4kTestShips.bare(guid, "CLASS_" + guid, "Ship " + guid, playability, null);
  }

  @NotNull
  private static P4kShipStorePledges dataset(@NotNull List<P4kShipStorePledge> entries) {
    return new P4kShipStorePledges(
        new P4kPledgeSnapshot(
            "https://robertsspaceindustries.com/ship-matrix/index",
            "digest",
            "2026-10-28",
            "2026-11-24",
            1,
            "reviewedCandidates"),
        entries);
  }

  @NotNull
  private static P4kCatalogue catalogue(
      @NotNull List<P4kShipStorePledge> entries, boolean complete) {
    return catalogue(List.of(), List.of(), dataset(entries), complete);
  }

  /**
   * Builds a catalogue holding only what the reconciler reads.
   *
   * @param ships the ships, for the playability of a row's GUID
   * @param bindings the {@code shipStoreSlugs} rows
   * @param pledges the pledge dataset
   * @param complete whether the head states the dataset complete
   * @return the catalogue
   */
  @NotNull
  private static P4kCatalogue catalogue(
      @NotNull List<P4kShipDto> ships,
      @NotNull List<P4kShipStoreSlug> bindings,
      @NotNull P4kShipStorePledges pledges,
      boolean complete) {
    P4kCatalogueHead head =
        new P4kCatalogueHead(null, null, Map.of(), true)
            .withCompleteness(P4kKind.SHIP_PLEDGE, complete);
    return new P4kCatalogue(
        head,
        List.of(),
        List.of(),
        ships,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        bindings,
        pledges,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        P4kCraftingReferences.of(List.of(), List.of(), null),
        P4kReputationCatalogue.EMPTY,
        P4kContractCatalogue.EMPTY,
        P4kGameTexts.EMPTY);
  }

  @NotNull
  private P4kImportContext apply(@NotNull P4kCatalogue catalogue, boolean createItemsAndShips) {
    return apply(catalogue, UUID.randomUUID(), createItemsAndShips);
  }

  /**
   * Starts an apply that creates and whose run is stored, as a stamped row refers to it.
   *
   * @param catalogue the catalogue
   * @return the run's context
   */
  @NotNull
  private P4kImportContext applyOfAStoredRun(@NotNull P4kCatalogue catalogue) {
    UUID runId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,"
            + " build_id, created_by, applied_at) VALUES (?, 'LIVE', 'sc-alpha-4.4', '4.4.0', 1,"
            + " 'pledge-test', ?, now())",
        runId,
        UUID.randomUUID());
    return apply(catalogue, runId, true);
  }

  @NotNull
  private P4kImportContext apply(
      @NotNull P4kCatalogue catalogue, @NotNull UUID runId, boolean createItemsAndShips) {
    return withManufacturers(
        P4kImportContext.forApply(
            catalogue,
            NOW,
            runId,
            new P4kApplyChoices(createItemsAndShips, false, false),
            Set.of()));
  }

  @NotNull
  private P4kImportContext preview(@NotNull P4kCatalogue catalogue) {
    return withManufacturers(P4kImportContext.forPreview(catalogue, NOW, Set.of()));
  }

  /**
   * Gives a run the stored manufacturers, which the manufacturer reconciler loads before the
   * pledges.
   *
   * @param context the run
   * @return the run
   */
  @NotNull
  private P4kImportContext withManufacturers(@NotNull P4kImportContext context) {
    context.indexManufacturerRows(
        new P4kRowIndex<>(
            manufacturerRepository.findAll(),
            context.p4kUuids(P4kKind.MANUFACTURER),
            Manufacturer::getScwikiUuid,
            context.keys(P4kKind.MANUFACTURER, P4kRowKey.CLASS_NAME, Manufacturer::getAbbreviation),
            context.keys(P4kKind.MANUFACTURER, P4kRowKey.NAME, Manufacturer::getName)));
    return context;
  }

  @NotNull
  private static UUID guid(@NotNull P4kShipStorePledge entry) {
    return P4kShipStorePledge.keyGuid(Objects.requireNonNull(entry.rsiId()));
  }

  @NotNull
  private static ReviewFinding finding(
      @NotNull P4kShipStorePledge entry, @NotNull P4kReviewReason reason, @Nullable ShipType row) {
    return new ReviewFinding(
        P4kKind.SHIP_PLEDGE, guid(entry), reason, row == null ? null : row.getId());
  }

  /**
   * Returns the run's pledge report rows without the sweep's own row.
   *
   * @param context the run
   * @return the rows in the order found
   */
  @NotNull
  private static List<P4kImportChange> pledgeRows(@NotNull P4kImportContext context) {
    return context.getReport().changes().stream()
        .filter(change -> change.getKind() == P4kKind.SHIP_PLEDGE)
        .filter(change -> change.getChangeType() != P4kChangeType.SWEEP_SKIPPED)
        .toList();
  }

  @NotNull
  private static List<Reported> reported(@NotNull P4kImportContext context) {
    return pledgeRows(context).stream()
        .map(change ->
            new Reported(
                change.getChangeType(),
                change.getGuid(),
                change.getFieldName(),
                change.getOldValue(),
                change.getNewValue(),
                change.getMatchKey()))
        .toList();
  }

  @NotNull
  private static Sweep sweep(@NotNull P4kImportContext context) {
    return context.getReport().sweepResult(P4kKind.SHIP_PLEDGE);
  }

  @NotNull
  private static Sweep sweep(
      @NotNull P4kSweepOutcome outcome, int known, int toStamp, int vanished) {
    return new Sweep(P4kKind.SHIP_PLEDGE, null, outcome, known, toStamp, vanished, 0, null);
  }

  @NotNull
  private static Counts counts(@NotNull P4kImportContext context) {
    return context.getReport().counts(P4kKind.SHIP_PLEDGE, P4kCompleteness.COMPLETE);
  }
}
