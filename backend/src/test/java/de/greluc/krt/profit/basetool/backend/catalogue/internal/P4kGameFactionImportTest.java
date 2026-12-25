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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The factions and the perk lists of the P4K catalogue are imported by GUID with their behaviour,
 * their links and their perks (REQ-P4K-090), from the fixture's real rows: BlacJac, the UEE Navy,
 * the generic hostile creatures and the factions of the Bounty Hunters Guild and the United
 * Wayfarers Club, and Wikelo's perk list beside the template.
 */
@SpringBootTest
@Transactional
class P4kGameFactionImportTest {

  private static final UUID BLACJAC = UUID.fromString("01bcfe41-40d7-48a6-bab2-eac7d902e9b2");
  private static final UUID CREATURES = UUID.fromString("06f294ce-5a79-49c3-88b9-e6ba023887a4");
  private static final UUID GUILD = UUID.fromString("29e65591-d776-49a4-9a98-eb1fd7c51fcc");
  private static final UUID NAVY = UUID.fromString("b2ee3a3c-5ca1-4179-b709-3ad9d2fb5fcd");
  private static final UUID GUILD_REPUTATION =
      UUID.fromString("6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97");
  private static final UUID TEMPLATE = UUID.fromString("15ab60f2-cb4c-4fb3-a627-a710c6aa4a18");
  private static final UUID WIKELO = UUID.fromString("3d1543be-bfb7-471e-b985-ef34a7a711b0");
  private static final UUID GUILD_SCOPE = UUID.fromString("d1eb915e-95c8-43a7-b5c7-a612bb7a16c9");
  private static final UUID GUILD_STEWARD = UUID.fromString("177eb8d1-729a-4867-a164-a083153b30af");
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");
  private static final String FACTIONS = "definitions.factions";
  private static final String PERK_LISTS = "definitions.reputationPerks";
  private static final String FACTION_REPUTATIONS = "definitions.factionReputations";
  private static final String GUID = "guid";
  private static final String VALUE = "value";
  private static final String ENCRYPTED_MARKER = "containsEncryptedSource";
  private static final String CREATURES_CLASS = "Faction_Creature_Hostile_Generic";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameFactionRepository factionRepository;
  @Autowired private ReputationPerkListRepository perkListRepository;
  @Autowired private FactionReputationRepository reputationRepository;
  @Autowired private ReputationScopeRepository scopeRepository;
  @Autowired private ReputationStandingRepository standingRepository;
  @Autowired private GameItemRepository itemRepository;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheFactionsWithTheirBehaviourAndLinks() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    GameFaction blacJac = stored(factionRepository, BLACJAC);
    assertThat(blacJac.getClassName()).isEqualTo("Faction_LawfulSecurity_BlacJac");
    assertThat(blacJac.getName()).isEqualTo("BlacJac");
    assertThat(blacJac.getNameDe()).isEqualTo("BlacJac");
    assertThat(blacJac.getFactionType()).isEqualTo(GameFactionType.PRIVATE_SECURITY);
    assertThat(blacJac.getDefaultReaction()).isEqualTo(GameFactionReaction.NEUTRAL);
    assertThat(blacJac.getAbleToArrest()).isTrue();
    assertThat(blacJac.getPolicesLawfulTrespass()).isTrue();
    assertThat(blacJac.getPolicesCriminality()).isTrue();
    assertThat(blacJac.getNoLegalRights()).isFalse();
    assertThat(blacJac.getFactionReputationId()).isNull();
    assertThat(blacJac.getAllyIds())
        .as("the ally the catalogue does not list is left out")
        .isEmpty();
    UUID creatures = stored(factionRepository, CREATURES).getId();
    assertThat(blacJac.getEnemyIds()).containsExactly(creatures);
    assertThat(blacJac.getFriendlyFire())
        .containsExactly(
            new GameFactionFriendlyFire(GameFactionReaction.NEUTRAL, false, UNENCRYPTED));

    GameFaction hostile = stored(factionRepository, CREATURES);
    assertThat(hostile.getFactionType()).isEqualTo(GameFactionType.UNLAWFUL);
    assertThat(hostile.getDefaultReaction()).isEqualTo(GameFactionReaction.HOSTILE);
    assertThat(hostile.getNoLegalRights()).isTrue();
    assertThat(hostile.getName()).as("an uninitialised name").isNull();
    assertThat(hostile.getFriendlyFire()).isEmpty();

    GameFaction navy = stored(factionRepository, NAVY);
    assertThat(navy.getFactionType()).isEqualTo(GameFactionType.LAW_ENFORCEMENT);
    assertThat(navy.getName()).isEqualTo("UEE Navy");
    assertThat(navy.getNameDe()).isNull();
    assertThat(navy.getEnemyIds()).containsExactly(creatures);

    assertThat(stored(factionRepository, GUILD).getFactionReputationId())
        .isEqualTo(stored(reputationRepository, GUILD_REPUTATION).getId());
  }

  @Test
  void anApply_storesThePerkLists_leavingOutEntriesWithoutAPerkAndLinksTheCatalogueLacks() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(stored(perkListRepository, TEMPLATE).getPerks()).isEmpty();
    ReputationPerkList wikelo = stored(perkListRepository, WIKELO);
    assertThat(wikelo.getClassName()).isEqualTo("PerkReputationList_Wikelo");
    assertThat(wikelo.getPerks())
        .extracting(ReputationPerk::perkName)
        .containsExactly("Helmet", "Core", "Arms", "Legs", "VOLT LMG");
    assertThat(wikelo.getPerks().getFirst())
        .isEqualTo(
            new ReputationPerk(
                null,
                null,
                "SPerkParamsItem",
                "Helmet",
                "Expo-hall Day 01",
                null,
                null,
                null,
                null,
                UNENCRYPTED));
  }

  @Test
  void anApply_attestsTheFactionsValuesLinksAndEntries_asTheirCellsMarkThem() {
    ObjectNode root = linkedTree();
    ObjectNode creatures = P4kReducedRecords.row(root, FACTIONS, GUID, CREATURES.toString());
    ((ObjectNode) creatures.get("defaultReaction")).put(ENCRYPTED_MARKER, true);
    ObjectNode core = perk(root, WIKELO, 1);
    ObjectNode corePerk = (ObjectNode) P4kReducedRecords.value(core.get("perk"));
    ((ObjectNode) corePerk.get("name")).put(ENCRYPTED_MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), true);

    GameFaction blacJac = stored(factionRepository, BLACJAC);
    P4kValueOrigins origins = blacJac.getP4kValueOrigins();
    assertThat(origins.originOf("class_name", blacJac.getClassName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("faction_type", blacJac.getFactionType())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("default_reaction", blacJac.getDefaultReaction()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("able_to_arrest", blacJac.getAbleToArrest()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("polices_lawful_trespass", blacJac.getPolicesLawfulTrespass()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("polices_criminality", blacJac.getPolicesCriminality()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("no_legal_rights", blacJac.getNoLegalRights()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("ally_ids", blacJac.getAllyIds())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("enemy_ids", blacJac.getEnemyIds())).isEqualTo(UNENCRYPTED);
    assertThat(origins.columns())
        .as("no faction reputation is stored, so none is attested")
        .doesNotContainKey("faction_reputation_id");
    GameFaction guild = stored(factionRepository, GUILD);
    assertThat(
            guild
                .getP4kValueOrigins()
                .originOf("faction_reputation_id", guild.getFactionReputationId()))
        .isEqualTo(UNENCRYPTED);
    GameFaction hostile = stored(factionRepository, CREATURES);
    assertThat(
            hostile.getP4kValueOrigins().originOf("default_reaction", hostile.getDefaultReaction()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(hostile.getP4kValueOrigins().originOf("faction_type", hostile.getFactionType()))
        .isEqualTo(UNENCRYPTED);

    ReputationPerkList wikelo = stored(perkListRepository, WIKELO);
    assertThat(wikelo.getP4kValueOrigins().originOf("class_name", wikelo.getClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(wikelo.getPerks())
        .extracting(ReputationPerk::perkName, ReputationPerk::p4kValueOrigin)
        .startsWith(
            tuple("Helmet", UNENCRYPTED),
            tuple("Core", P4kValueOrigin.ENCRYPTED),
            tuple("Arms", UNENCRYPTED));
  }

  @Test
  void aPreview_attestsNoOrigin() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode blacJacRow = P4kReducedRecords.row(root, FACTIONS, GUID, BLACJAC.toString());
    ((ObjectNode) blacJacRow.get("factionType")).put(ENCRYPTED_MARKER, true);
    ((ObjectNode) blacJacRow.get("enemyFactions")).put(ENCRYPTED_MARKER, true);

    runs.previewWithReport(P4kTestCatalogues.bytes(root));

    GameFaction blacJac = stored(factionRepository, BLACJAC);
    P4kValueOrigins origins = blacJac.getP4kValueOrigins();
    assertThat(origins.originOf("faction_type", blacJac.getFactionType())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("enemy_ids", blacJac.getEnemyIds())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aPerk_linksTheScopeStandingAndItemTheCatalogueLists_andAFactionReputationItsPerkList() {
    runs.apply(P4kTestCatalogues.bytes(linkedTree()), true);

    ReputationPerk linked = stored(perkListRepository, WIKELO).getPerks().getFirst();
    assertThat(linked.scopeId()).isEqualTo(stored(scopeRepository, GUILD_SCOPE).getId());
    assertThat(linked.standingId()).isEqualTo(stored(standingRepository, GUILD_STEWARD).getId());
    assertThat(linked.rewardItemId()).isEqualTo(stored(itemRepository, SMG).getId());
    assertThat(stored(reputationRepository, GUILD_REPUTATION).getPerkListIds())
        .containsExactly(stored(perkListRepository, WIKELO).getId());
  }

  @Test
  void aPerkWhoseRewardTheRunCreates_isOneChangedList_whichThePreviewReportsAlike() {
    byte[] catalogue = P4kTestCatalogues.bytes(linkedTree());
    runs.apply(catalogue, false);
    assertThat(stored(perkListRepository, WIKELO).getPerks().getFirst().rewardItemId()).isNull();

    final P4kImportService.P4kPreview preview = runs.previewWithReport(catalogue);
    assertThat(stored(perkListRepository, WIKELO).getPerks().getFirst().rewardItemId()).isNull();
    P4kImportResultDto applied = runs.apply(catalogue, true);

    assertThat(stored(perkListRepository, WIKELO).getPerks().getFirst().rewardItemId())
        .isEqualTo(stored(itemRepository, SMG).getId());
    assertThat(applied.reputationPerkLists().enriched()).isEqualTo(1);
    assertThat(preview.result().reputationPerkLists()).isEqualTo(applied.reputationPerkLists());
    assertThat(P4kImportRuns.lines(preview.changes(), P4kKind.REPUTATION_PERK_LIST))
        .containsExactlyElementsOf(
            P4kImportRuns.lines(
                P4kImportRuns.report(changeRepository, applied.runId()),
                P4kKind.REPUTATION_PERK_LIST));
  }

  @Test
  void anItemMerge_movesAPerksRewardOntoTheSurvivingItem() {
    runs.apply(P4kTestCatalogues.bytes(linkedTree()), true);
    UUID retired = stored(itemRepository, SMG).getId();
    UUID survivor =
        itemRepository.findAll().stream()
            .map(GameItem::getId)
            .filter(id -> !id.equals(retired))
            .findFirst()
            .orElseThrow();

    int moved = reassignments.perkRewards(retired, survivor);
    entityManager.clear();

    assertThat(moved).isEqualTo(1);
    assertThat(stored(perkListRepository, WIKELO).getPerks().getFirst().rewardItemId())
        .isEqualTo(survivor);
  }

  @Test
  void aSecondApply_matchesEveryRow_andChangesNone() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertUnchanged(second.gameFactions(), 5);
    assertUnchanged(second.reputationPerkLists(), 2);
  }

  @Test
  void aChangedReaction_isOneChangedFaction_whichThePreviewReportsAlike() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, FACTIONS, GUID, CREATURES.toString());
    ((ObjectNode) row.get("defaultReaction")).put(VALUE, "Neutral");
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    assertThat(stored(factionRepository, CREATURES).getDefaultReaction())
        .isEqualTo(GameFactionReaction.HOSTILE);
    P4kImportResultDto result = runs.apply(catalogue, false);

    assertThat(result.gameFactions()).isNotNull();
    assertThat(result.gameFactions().enriched()).isEqualTo(1);
    List<String> applied =
        P4kImportRuns.lines(
            P4kImportRuns.report(changeRepository, result.runId()), P4kKind.GAME_FACTION);
    assertThat(applied).containsExactly("CHANGED " + CREATURES_CLASS + " default_reaction");
    assertThat(P4kImportRuns.lines(previewed, P4kKind.GAME_FACTION))
        .containsExactlyElementsOf(applied);
    assertThat(stored(factionRepository, CREATURES).getDefaultReaction())
        .isEqualTo(GameFactionReaction.NEUTRAL);
  }

  @Test
  void aFactionTypeTheBasetoolDoesNotKnow_isStoredAsNone_andReported() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, FACTIONS, GUID, CREATURES.toString());
    ((ObjectNode) row.get("factionType")).put(VALUE, "Wildlife");

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(result.gameFactions()).isNotNull();
    assertThat(result.gameFactions().unknownValues()).isEqualTo(1);
    assertThat(
            P4kImportRuns.lines(
                P4kImportRuns.report(changeRepository, result.runId()), P4kKind.GAME_FACTION))
        .contains("UNKNOWN_VALUE " + CREATURES_CLASS + " factionType");
    assertThat(stored(factionRepository, CREATURES).getFactionType()).isNull();
  }

  @Test
  void aCompleteCatalogueWithoutAFaction_stampsItsRow() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, FACTIONS, GUID, NAVY.toString());
    P4kReducedRecords.remove(root, PERK_LISTS, GUID, TEMPLATE.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(stored(factionRepository, NAVY).getP4kDeletedAt()).isNotNull();
    assertThat(stored(factionRepository, BLACJAC).getP4kDeletedAt()).isNull();
    assertThat(stored(perkListRepository, TEMPLATE).getP4kDeletedAt()).isNotNull();
    assertThat(stored(perkListRepository, WIKELO).getP4kDeletedAt()).isNull();
  }

  /**
   * Finds the stored row of a GUID.
   *
   * @param repository the kind's repository
   * @param guid the P4K GUID
   * @param <E> the row type
   * @return the row
   */
  private static <E extends P4kKeyedRow> E stored(JpaRepository<E, UUID> repository, UUID guid) {
    return repository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Asserts that a second run matched every record of a kind and changed none.
   *
   * @param counts the kind's counts
   * @param records the kind's records in the fixture
   */
  private static void assertUnchanged(P4kImportResultDto.Counts counts, int records) {
    assertThat(counts).isNotNull();
    assertThat(counts.matched()).isEqualTo(records);
    assertThat(counts.enriched()).isZero();
    assertThat(counts.created()).isZero();
  }

  /**
   * Builds the fixture with Wikelo's first perk naming the guild's scope, the guild steward and the
   * SMG, and with the guild's faction reputation naming Wikelo's perk list.
   *
   * @return the catalogue tree
   */
  private static ObjectNode linkedTree() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode helmet = perk(root, WIKELO, 0);
    relink((ObjectNode) helmet.get("scope"), GUILD_SCOPE);
    relink((ObjectNode) helmet.get("standing"), GUILD_STEWARD);
    ObjectNode perk = (ObjectNode) P4kReducedRecords.value(helmet.get("perk"));
    relink((ObjectNode) perk.get("details").get("rewardItem"), SMG);
    ObjectNode guild =
        P4kReducedRecords.row(root, FACTION_REPUTATIONS, GUID, GUILD_REPUTATION.toString());
    ObjectNode lists = (ObjectNode) guild.get("allies").deepCopy();
    ArrayNode links = (ArrayNode) P4kReducedRecords.value(lists);
    links.removeAll();
    links.add(relink((ObjectNode) guild.get("reputationContextPropertiesUi").deepCopy(), WIKELO));
    guild.set("perkReputationRewardList", lists);
    return root;
  }

  /**
   * Returns an entry of a perk list.
   *
   * @param root the catalogue tree
   * @param list the perk list's GUID
   * @param index the entry's position in the list
   * @return the entry, naming the scope, the standing and the perk
   */
  private static ObjectNode perk(ObjectNode root, UUID list, int index) {
    ObjectNode row = P4kReducedRecords.row(root, PERK_LISTS, GUID, list.toString());
    ArrayNode perks = (ArrayNode) P4kReducedRecords.value(row.get("perks"));
    return (ObjectNode) P4kReducedRecords.value(perks.get(index));
  }

  /**
   * Points a link cell at another GUID.
   *
   * @param link the link cell
   * @param target the GUID
   * @return the link
   */
  private static ObjectNode relink(ObjectNode link, UUID target) {
    ObjectNode value = (ObjectNode) P4kReducedRecords.value(link);
    ((ObjectNode) value.get(GUID)).put(VALUE, target.toString());
    return link;
  }
}
