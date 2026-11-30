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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerTextMappingRefusedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An administrator's mappings of the loaner matrix's texts: the loaner-target rule and resting, the
 * confirmation by selection, each text's own counter, the audit events and the ship-type merge
 * (REQ-HANGAR-027, REQ-HANGAR-028, REQ-DATA-042).
 */
@SpringBootTest
class LoanerTextMappingsIntegrationTest {

  private static final String TAG = "Mappings test";
  private static final String PREFIX = TAG + " ";
  private static final String NO_LOANER_CHANGE = " members=0 loanersAdded=0 loanersRemoved=0";

  @Autowired private ApplicationContext context;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixTextReads reads;
  @Autowired private LoanerMatrixTextRepository textRepository;
  @Autowired private LoanerTextShipTypeReferences references;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures seed;

  @BeforeEach
  void setUp() {
    clean();
    seed = HangarFixtures.of(context).withTag(TAG);
  }

  @AfterEach
  void tearDown() {
    clean();
  }

  @Test
  void aShipTextMapsToAnyShipTypesAndItsConfirmationIsRecorded() {
    ShipType nautilus = seed.shipType("Nautilus", false);
    ShipType solstice = seed.shipType("Nautilus Solstice Edition", false);
    LoanerMatrixText text = text(LoanerTextKind.SHIP, "Nautilus");

    LoanerMatrixTextDto confirmed =
        mappings.map(text.getId(), 0, List.of(nautilus.getId(), solstice.getId()));

    assertThat(confirmed.status()).isEqualTo(LoanerTextStatus.CONFIRMED);
    assertThat(confirmed.shipTypes())
        .extracting(LoanerMappedShipTypeDto::name)
        .containsExactly(PREFIX + "Nautilus", PREFIX + "Nautilus Solstice Edition");
    assertThat(confirmed.version()).isGreaterThan(0);
    assertThat(audit("CATALOGUE_LOANER_TEXT_CONFIRMED", text.getId()))
        .containsEntry("subject_label", PREFIX + "Nautilus")
        .containsEntry(
            "details", "kind=SHIP to=" + sortedIds(nautilus, solstice) + NO_LOANER_CHANGE);
  }

  @Test
  void aLoanerTextMapsOnlyToAFlightReadyGameType_hiddenOrNot() {
    LoanerMatrixText text = text(LoanerTextKind.LOANER, "Polaris");
    ShipType notInGame = seed.shipType("Polaris without GUID", false);
    ShipType retired = seed.shipType("Polaris retired", true);
    jdbc.update("UPDATE ship_type SET p4k_deleted_at = now() WHERE id = ?", retired.getId());
    ShipType concept = seed.shipType("Polaris concept", true);
    transactionTemplate.executeWithoutResult(_ ->
        shipTypeRepository.changeConceptOverrideIfVersionMatches(
            concept.getId(), ConceptOverride.CONCEPT_SHIP, 0));
    ShipType hidden = seed.shipType("Polaris hidden", true);
    jdbc.update("UPDATE ship_type SET hidden = TRUE WHERE id = ?", hidden.getId());

    for (ShipType refused : List.of(notInGame, retired, concept)) {
      assertThatThrownBy(() -> mappings.map(text.getId(), 0, List.of(refused.getId())))
          .isInstanceOfSatisfying(
              LoanerTextMappingRefusedException.class,
              refusal ->
                  assertThat(refusal.getReason())
                      .isEqualTo(LoanerTextMappingRefusedException.Reason.NOT_A_LOANER_TARGET));
    }
    assertThat(mappings.map(text.getId(), 0, List.of(hidden.getId())).status())
        .isEqualTo(LoanerTextStatus.CONFIRMED);
  }

  @Test
  void thePickerOffersEveryTypeForAShipTextAndOnlyFlightReadyGameTypesForALoanerText() {
    ShipType flightReady = seed.shipType("Picker flight ready", true);
    ShipType notInGame = seed.shipType("Picker not in game", false);

    assertThat(reads.shipTypeOptions(LoanerTextKind.SHIP, "mappings TEST picker"))
        .containsExactly(
            new LoanerShipTypeOptionDto(flightReady.getId(), flightReady.getName()),
            new LoanerShipTypeOptionDto(notInGame.getId(), notInGame.getName()));
    assertThat(reads.shipTypeOptions(LoanerTextKind.LOANER, PREFIX + "picker"))
        .containsExactly(new LoanerShipTypeOptionDto(flightReady.getId(), flightReady.getName()));
  }

  @Test
  void aMappedLoanerTypeThatStopsQualifyingRestsAndTheMappingStays() {
    ShipType polaris = seed.shipType("Polaris", true);
    LoanerMatrixText text = text(LoanerTextKind.LOANER, "Polaris");
    mappings.map(text.getId(), 0, List.of(polaris.getId()));

    jdbc.update("UPDATE ship_type SET p4k_deleted_at = now() WHERE id = ?", polaris.getId());

    LoanerMatrixTextsDto texts = reads.texts();
    LoanerMatrixTextDto rested = find(texts, text.getId());
    assertThat(rested.status()).isEqualTo(LoanerTextStatus.RESTING);
    assertThat(rested.shipTypes())
        .containsExactly(new LoanerMappedShipTypeDto(polaris.getId(), PREFIX + "Polaris", true));
    assertThat(texts.counts().resting()).isEqualTo(1);

    jdbc.update("UPDATE ship_type SET p4k_deleted_at = NULL WHERE id = ?", polaris.getId());
    assertThat(find(reads.texts(), text.getId()).status()).isEqualTo(LoanerTextStatus.CONFIRMED);
  }

  @Test
  void remappingIgnoringAndMappingAnIgnoredTextEachRecordTheirOwnAct() {
    ShipType first = seed.shipType("Hull D", false);
    ShipType second = seed.shipType("Hull E", false);
    LoanerMatrixText text = text(LoanerTextKind.SHIP, "Hull D, E");
    LoanerMatrixTextDto confirmed = mappings.map(text.getId(), 0, List.of(first.getId()));

    LoanerMatrixTextDto remapped =
        mappings.map(text.getId(), confirmed.version(), List.of(first.getId(), second.getId()));
    LoanerMatrixTextDto ignored = mappings.ignore(text.getId(), remapped.version());
    LoanerMatrixTextDto unignored =
        mappings.map(text.getId(), ignored.version(), List.of(second.getId()));

    assertThat(remapped.version()).isGreaterThan(confirmed.version());
    assertThat(ignored.status()).isEqualTo(LoanerTextStatus.IGNORED);
    assertThat(ignored.shipTypes()).isEmpty();
    assertThat(unignored.status()).isEqualTo(LoanerTextStatus.CONFIRMED);
    assertThat(audit("CATALOGUE_LOANER_TEXT_REMAPPED", text.getId()))
        .containsEntry(
            "details",
            "kind=SHIP from="
                + first.getId()
                + " to="
                + sortedIds(first, second)
                + NO_LOANER_CHANGE);
    assertThat(audit("CATALOGUE_LOANER_TEXT_IGNORED", text.getId()))
        .containsEntry("details", "kind=SHIP from=" + sortedIds(first, second) + NO_LOANER_CHANGE);
    assertThat(audit("CATALOGUE_LOANER_TEXT_UNIGNORED", text.getId()))
        .containsEntry("details", "kind=SHIP to=" + second.getId() + NO_LOANER_CHANGE);
  }

  @Test
  void aStaleCounterIsRefusedOnTheSameTextOnly() {
    ShipType shipType = seed.shipType("Kraken", false);
    LoanerMatrixText kraken = text(LoanerTextKind.SHIP, "Kraken");
    LoanerMatrixText odin = text(LoanerTextKind.SHIP, "Odin");
    mappings.map(kraken.getId(), 0, List.of(shipType.getId()));

    assertThatThrownBy(() -> mappings.ignore(kraken.getId(), 0))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(mappings.ignore(odin.getId(), 0).status()).isEqualTo(LoanerTextStatus.IGNORED);
  }

  @Test
  void theSelectedOpenTextsAreConfirmedInOneStepEachWithItsOwnAct() {
    ShipType polaris = seed.shipType("Polaris", true);
    ShipType carrack = seed.shipType("Carrack", true);
    LoanerMatrixText first = text(LoanerTextKind.LOANER, PREFIX + "Polaris");
    LoanerMatrixText second = text(LoanerTextKind.LOANER, PREFIX + "Carrack");
    assertThat(find(reads.texts(), first.getId()).proposal())
        .isEqualTo(new LoanerMappedShipTypeDto(polaris.getId(), PREFIX + "Polaris", false));
    assertThat(find(reads.texts(), first.getId()).proposalSource())
        .isEqualTo(LoanerProposalSource.NAME_MATCH);

    int confirmed =
        mappings.confirmSelected(
            List.of(
                new LoanerTextChoice(first.getId(), 0L, List.of(polaris.getId())),
                new LoanerTextChoice(second.getId(), 0L, List.of(carrack.getId()))));

    assertThat(confirmed).isEqualTo(2);
    assertThat(find(reads.texts(), first.getId()).status()).isEqualTo(LoanerTextStatus.CONFIRMED);
    assertThat(find(reads.texts(), second.getId()).status()).isEqualTo(LoanerTextStatus.CONFIRMED);
    assertThat(audit("CATALOGUE_LOANER_TEXT_CONFIRMED", first.getId())).isNotEmpty();
    assertThat(audit("CATALOGUE_LOANER_TEXT_CONFIRMED", second.getId())).isNotEmpty();
  }

  @Test
  void aGroupedTextOrOneWithoutAProposalIsFlaggedAndRefusedInASelection_andNothingIsTaken() {
    ShipType polaris = seed.shipType("Polaris", true);
    LoanerMatrixText plain = text(LoanerTextKind.LOANER, PREFIX + "Polaris");
    LoanerMatrixText grouped = text(LoanerTextKind.LOANER, PREFIX + "Polaris + Carrack");
    LoanerMatrixText unknown = text(LoanerTextKind.LOANER, PREFIX + "Unknown Zzyzx");
    assertThat(find(reads.texts(), grouped.getId()).flag()).isEqualTo(LoanerTextFlag.GROUPED);
    assertThat(find(reads.texts(), unknown.getId()).flag()).isEqualTo(LoanerTextFlag.NO_PROPOSAL);
    assertThat(find(reads.texts(), plain.getId()).flag()).isNull();

    for (LoanerMatrixText flagged : List.of(grouped, unknown)) {
      assertThatThrownBy(() ->
              mappings.confirmSelected(
                  List.of(
                      new LoanerTextChoice(plain.getId(), 0L, List.of(polaris.getId())),
                      new LoanerTextChoice(flagged.getId(), 0L, List.of(polaris.getId())))))
          .isInstanceOfSatisfying(
              LoanerTextMappingRefusedException.class,
              refusal ->
                  assertThat(refusal.getReason())
                      .isEqualTo(LoanerTextMappingRefusedException.Reason.CONFIRM_ALONE));
    }
    assertThat(find(reads.texts(), plain.getId()).status()).isEqualTo(LoanerTextStatus.OPEN);
    assertThat(mappings.map(grouped.getId(), 0, List.of(polaris.getId())).status())
        .isEqualTo(LoanerTextStatus.CONFIRMED);
  }

  @Test
  void aShipTypeMergeMovesTheMappingsOntoTheSurvivorAndAMappedTypeIsReferenced() {
    ShipType retired = seed.shipType("Merge retired", false);
    ShipType survivor = seed.shipType("Merge survivor", false);
    LoanerMatrixText onlyRetired = text(LoanerTextKind.SHIP, "Merge one");
    LoanerMatrixText both = text(LoanerTextKind.SHIP, "Merge both");
    mappings.map(onlyRetired.getId(), 0, List.of(retired.getId()));
    mappings.map(both.getId(), 0, List.of(retired.getId(), survivor.getId()));

    Set<UUID> referenced =
        transactionTemplate.execute(
            _ -> references.referencedShipTypes(List.of(retired.getId(), UUID.randomUUID())));
    assertThat(referenced).containsExactly(retired.getId());
    Integer moved =
        transactionTemplate.execute(
            _ -> references.reassignShipType(retired.getId(), survivor.getId()));

    assertThat(moved).isEqualTo(2);
    assertThat(find(reads.texts(), onlyRetired.getId()).shipTypes())
        .extracting(LoanerMappedShipTypeDto::id)
        .containsExactly(survivor.getId());
    assertThat(find(reads.texts(), both.getId()).shipTypes())
        .extracting(LoanerMappedShipTypeDto::id)
        .containsExactly(survivor.getId());
  }

  private LoanerMatrixText text(LoanerTextKind kind, String text) {
    return textRepository.saveAndFlush(
        LoanerMatrixText.open(kind, text.startsWith(PREFIX) ? text : PREFIX + text));
  }

  private static LoanerMatrixTextDto find(LoanerMatrixTextsDto texts, UUID id) {
    return texts.texts().stream().filter(text -> text.id().equals(id)).findFirst().orElseThrow();
  }

  private Map<String, Object> audit(String eventType, UUID subjectId) {
    return jdbc
        .queryForList(
            "SELECT subject_label, details FROM audit_event WHERE event_type = ? AND subject_id ="
                + " ?",
            eventType,
            subjectId)
        .stream()
        .findFirst()
        .orElse(Map.of());
  }

  private static String sortedIds(ShipType... shipTypes) {
    return String.join(
        ",", Stream.of(shipTypes).map(shipType -> shipType.getId().toString()).sorted().toList());
  }

  private void clean() {
    jdbc.update("DELETE FROM loaner_matrix_text WHERE text LIKE ?", PREFIX + "%");
    jdbc.update("DELETE FROM ship_type WHERE name LIKE ?", PREFIX + "%");
  }
}
