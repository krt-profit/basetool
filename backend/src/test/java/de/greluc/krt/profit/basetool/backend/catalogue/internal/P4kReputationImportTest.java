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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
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
 * The reputation records of the P4K catalogue are imported by GUID with their ladders, contexts,
 * thresholds and the scopes released contracts grant (REQ-P4K-089), from the fixture's real rows:
 * the Bounty Hunters Guild, the United Wayfarers Club and the Civilian Defense Force.
 */
@SpringBootTest
@Transactional
class P4kReputationImportTest {

  private static final UUID GUILD = UUID.fromString("6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97");
  private static final UUID WAYFARERS = UUID.fromString("f9a36b95-12b8-4fe3-a465-cec1d548c94b");
  private static final UUID DEFENSE_FORCE = UUID.fromString("c618bb17-61cb-462c-8b51-8d4dfcb527de");
  private static final UUID GUILD_SCOPE = UUID.fromString("d1eb915e-95c8-43a7-b5c7-a612bb7a16c9");
  private static final UUID STANDING_SCOPE =
      UUID.fromString("d31bd373-35ab-4ea4-b0a7-0ccc867ef082");
  private static final UUID GUILD_CONTEXT = UUID.fromString("72566f62-dff6-41d7-9267-974c0498abe8");
  private static final UUID AFFINITY_CONTEXT =
      UUID.fromString("91361d44-c4c6-447d-be04-27b66f66c2c1");
  private static final UUID NOT_ELIGIBLE = UUID.fromString("42694896-f29a-45ec-a7bc-7ab1a649db89");
  private static final UUID GUILD_STEWARD = UUID.fromString("177eb8d1-729a-4867-a164-a083153b30af");
  private static final UUID HOSTILE = UUID.fromString("af6fff58-f725-4739-bdfa-256e98d19d18");
  private static final UUID JUNIOR_CONTRACTOR =
      UUID.fromString("fc15a087-8f8f-4cad-bc45-2e6617d7a363");
  private static final UUID WAYFARERS_CONTRACT =
      UUID.fromString("0ada3f08-3f76-46ec-96e2-fc0f856b8eeb");
  private static final String RELATION_STANDING = "RelationStandingParams";
  private static final String STANDINGS = "definitions.reputationStandings";
  private static final String SCOPES = "definitions.reputationScopes";
  private static final String FACTIONS = "definitions.factionReputations";
  private static final String CONTRACTS = "projections.contracts";
  private static final String GUID = "guid";
  private static final String ENCRYPTED_MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ReputationStandingRepository standingRepository;
  @Autowired private ReputationScopeRepository scopeRepository;
  @Autowired private ReputationContextRepository contextRepository;
  @Autowired private FactionReputationRepository factionRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheStandingsAndTheScopeLadders() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    ReputationStanding steward = stored(standingRepository, GUILD_STEWARD);
    assertThat(steward.getClassName())
        .isEqualTo("ReputationStanding_Bounty_MasterAgent_BountyHuntersGuild");
    assertThat(steward.getName()).isEqualTo("Guild Steward");
    assertThat(steward.getNameDe()).isEqualTo("Gildenaufseher");
    assertThat(steward.getPerkDescription()).isEqualTo("Additional Contracts");
    assertThat(steward.getPerkDescriptionDe()).isEqualTo("Zusätzliche Aufträge");
    assertThat(steward.getMinReputation()).isEqualTo(480_000L);
    assertThat(steward.getGated()).isFalse();
    ReputationStanding notEligible = stored(standingRepository, NOT_ELIGIBLE);
    assertThat(notEligible.getMinReputation()).isEqualTo(-1_000L);
    assertThat(notEligible.getDriftReputation()).isEqualTo(250L);
    assertThat(notEligible.getDriftTimeHours()).isEqualTo(1.0);

    ReputationScope scope = stored(scopeRepository, GUILD_SCOPE);
    assertThat(scope.getScopeName()).isEqualTo("BountyHunter_BountyHuntersGuild");
    assertThat(scope.getName()).isEqualTo("Bounty Hunting");
    assertThat(scope.getNameDe()).isEqualTo("Kopfgeldjagd");
    assertThat(scope.getInitialReputation()).isZero();
    assertThat(scope.getReputationCeiling()).isEqualTo(480_001L);
    List<UUID> ladder = standingGuids(scope.getStandingIds());
    assertThat(ladder).hasSize(8).startsWith(NOT_ELIGIBLE).endsWith(GUILD_STEWARD);
  }

  @Test
  void anApply_linksTheFactionsToTheirContextThresholdsAndEarnedScopes() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    UUID guildScope = stored(scopeRepository, GUILD_SCOPE).getId();
    UUID standingScope = stored(scopeRepository, STANDING_SCOPE).getId();
    ReputationContext guildContext = stored(contextRepository, GUILD_CONTEXT);
    assertThat(guildContext.getSortOrderScope()).isEqualTo("Alphabetical");
    assertThat(guildContext.getScopeIds()).containsExactly(guildScope);
    assertThat(guildContext.getPrimaryScopeId())
        .as("the Affinity scope the catalogue does not list is left out")
        .isNull();

    FactionReputation guild = stored(factionRepository, GUILD);
    assertThat(guild.getClassName()).isEqualTo("FactionReputation_Lawful_BountyHuntersGuild");
    assertThat(guild.getRecordName()).isEqualTo("(Default)");
    assertThat(guild.getName()).isEqualTo("Bounty Hunters Guild");
    assertThat(guild.getNameDe()).isEqualTo("Kopfgeldjägergilde");
    assertThat(guild.getLawful()).isTrue();
    assertThat(guild.getNpc()).isFalse();
    assertThat(guild.getContextId()).isEqualTo(guildContext.getId());
    assertThat(guild.getHostility())
        .isEqualTo(
            new FactionStandingRule(
                RELATION_STANDING, standingScope, stored(standingRepository, HOSTILE).getId()));
    assertThat(guild.getAllied())
        .isEqualTo(
            new FactionStandingRule(
                RELATION_STANDING,
                standingScope,
                stored(standingRepository, JUNIOR_CONTRACTOR).getId()));
    assertThat(guild.getEarnedScopeIds())
        .as("the guild's only contract of the fixture is not for release")
        .isEmpty();

    FactionReputation wayfarers = stored(factionRepository, WAYFARERS);
    assertThat(wayfarers.getContextId())
        .isEqualTo(stored(contextRepository, AFFINITY_CONTEXT).getId());
    assertThat(wayfarers.getNameDe()).isNull();
    assertThat(wayfarers.getEarnedScopeIds()).containsExactly(standingScope);
    assertThat(stored(factionRepository, DEFENSE_FORCE).getEarnedScopeIds()).isEmpty();
  }

  @Test
  void aSecondApply_matchesEveryRow_andChangesNone() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    P4kImportResultDto second = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertUnchanged(second.reputationStandings(), 16);
    assertUnchanged(second.reputationScopes(), 2);
    assertUnchanged(second.reputationContexts(), 2);
    assertUnchanged(second.factionReputations(), 3);
  }

  @Test
  void aLadderThatGainsAStanding_isOneChangedScope() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    addToLadder(root, STANDING_SCOPE, HOSTILE);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(result.reputationScopes()).isNotNull();
    assertThat(result.reputationScopes().enriched()).isEqualTo(1);
    assertThat(
            P4kImportRuns.lines(
                P4kImportRuns.report(changeRepository, result.runId()), P4kKind.REPUTATION_SCOPE))
        .containsExactly("CHANGED FactionReputationScope standing_ids");
    assertThat(standingGuids(stored(scopeRepository, STANDING_SCOPE).getStandingIds()))
        .hasSize(8)
        .endsWith(HOSTILE);
  }

  @Test
  void anAllyTheCatalogueDoesNotList_isLeftOut() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode guild = P4kReducedRecords.row(root, FACTIONS, GUID, GUILD.toString());
    ArrayNode allies = (ArrayNode) P4kReducedRecords.value(guild.get("allies"));
    allies.add(factionLink(guild, WAYFARERS));
    allies.add(factionLink(guild, UUID.fromString("0f000000-0000-4000-8000-000000000001")));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(factionRepository, GUILD).getAllyIds())
        .containsExactly(stored(factionRepository, WAYFARERS).getId());
  }

  @Test
  void aContractNotForRelease_grantsNoScope_whileStatedContractsReplaceTheStoredScopes() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(root, CONTRACTS, GUID, WAYFARERS_CONTRACT.toString())
        .put("notForRelease", true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(factionRepository, WAYFARERS).getEarnedScopeIds()).isEmpty();
  }

  @Test
  void partialContracts_keepTheStoredEarnedScopes() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, CONTRACTS, GUID, WAYFARERS_CONTRACT.toString());
    P4kReducedRecords.partial(root, CONTRACTS);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(factionRepository, WAYFARERS).getEarnedScopeIds())
        .containsExactly(stored(scopeRepository, STANDING_SCOPE).getId());
  }

  @Test
  void aPreview_reportsWhatTheApplyWrites_andWritesNothing() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    addToLadder(root, STANDING_SCOPE, HOSTILE);
    P4kReducedRecords.remove(root, CONTRACTS, GUID, WAYFARERS_CONTRACT.toString());
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();

    assertThat(standingGuids(stored(scopeRepository, STANDING_SCOPE).getStandingIds())).hasSize(7);
    assertThat(stored(factionRepository, WAYFARERS).getEarnedScopeIds()).hasSize(1);
    List<P4kImportChange> applied =
        P4kImportRuns.report(changeRepository, runs.apply(catalogue, false).runId());
    for (P4kKind kind : List.of(P4kKind.REPUTATION_SCOPE, P4kKind.FACTION_REPUTATION)) {
      assertThat(P4kImportRuns.lines(applied, kind))
          .isNotEmpty()
          .containsExactlyInAnyOrderElementsOf(P4kImportRuns.lines(previewed, kind));
    }
  }

  @Test
  void anApply_attestsTheOriginOfEveryValueAndLink_asItsCellsMarkThem() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode stewardRow = P4kReducedRecords.row(root, STANDINGS, GUID, GUILD_STEWARD.toString());
    ((ObjectNode) stewardRow.get("minReputation")).put(ENCRYPTED_MARKER, true);
    ObjectNode guildRow = P4kReducedRecords.row(root, FACTIONS, GUID, GUILD.toString());
    ((ObjectNode) guildRow.get("hostilityParams")).put(ENCRYPTED_MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ReputationStanding steward = stored(standingRepository, GUILD_STEWARD);
    P4kValueOrigins standingOrigins = steward.getP4kValueOrigins();
    assertThat(standingOrigins.originOf("min_reputation", steward.getMinReputation()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(standingOrigins.originOf("class_name", steward.getClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(standingOrigins.originOf("record_name", steward.getRecordName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(standingOrigins.originOf("gated", steward.getGated())).isEqualTo(UNENCRYPTED);
    assertThat(standingOrigins.originOf("drift_reputation", steward.getDriftReputation()))
        .isEqualTo(UNENCRYPTED);
    assertThat(standingOrigins.originOf("drift_time_hours", steward.getDriftTimeHours()))
        .isEqualTo(UNENCRYPTED);

    ReputationScope scope = stored(scopeRepository, GUILD_SCOPE);
    P4kValueOrigins scopeOrigins = scope.getP4kValueOrigins();
    assertThat(scopeOrigins.originOf("standing_ids", scope.getStandingIds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(scopeOrigins.originOf("scope_name", scope.getScopeName())).isEqualTo(UNENCRYPTED);
    assertThat(scopeOrigins.originOf("initial_reputation", scope.getInitialReputation()))
        .isEqualTo(UNENCRYPTED);
    assertThat(scopeOrigins.originOf("reputation_ceiling", scope.getReputationCeiling()))
        .isEqualTo(UNENCRYPTED);

    ReputationContext context = stored(contextRepository, GUILD_CONTEXT);
    P4kValueOrigins contextOrigins = context.getP4kValueOrigins();
    assertThat(contextOrigins.originOf("scope_ids", context.getScopeIds())).isEqualTo(UNENCRYPTED);
    assertThat(contextOrigins.originOf("sort_order_scope", context.getSortOrderScope()))
        .isEqualTo(UNENCRYPTED);
    assertThat(contextOrigins.columns())
        .as("a primary scope the catalogue does not list is stored as none and not attested")
        .doesNotContainKey("primary_scope_id");

    FactionReputation guild = stored(factionRepository, GUILD);
    P4kValueOrigins guildOrigins = guild.getP4kValueOrigins();
    assertThat(guildOrigins.originOf("hostility", guild.getHostility()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(guildOrigins.originOf("allied", guild.getAllied())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("context_id", guild.getContextId())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("lawful", guild.getLawful())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("npc", guild.getNpc())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("ally_ids", guild.getAllyIds())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("enemy_ids", guild.getEnemyIds())).isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("perk_list_ids", guild.getPerkListIds()))
        .isEqualTo(UNENCRYPTED);
    assertThat(guildOrigins.originOf("earned_scope_ids", guild.getEarnedScopeIds()))
        .as("the guild's only gain and its contract's release flags are marked unencrypted")
        .isEqualTo(UNENCRYPTED);
    FactionReputation wayfarers = stored(factionRepository, WAYFARERS);
    assertThat(
            wayfarers
                .getP4kValueOrigins()
                .originOf("earned_scope_ids", wayfarers.getEarnedScopeIds()))
        .isEqualTo(UNENCRYPTED);
    FactionReputation defenseForce = stored(factionRepository, DEFENSE_FORCE);
    assertThat(
            defenseForce
                .getP4kValueOrigins()
                .originOf("earned_scope_ids", defenseForce.getEarnedScopeIds()))
        .as("no gain names the faction, so nothing marks its earned scopes")
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anEncryptedGain_attestsTheFactionsEarnedScopesEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode contract =
        P4kReducedRecords.row(root, CONTRACTS, GUID, WAYFARERS_CONTRACT.toString());
    ((ObjectNode) contract.get("reputationGains")).put(ENCRYPTED_MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    FactionReputation wayfarers = stored(factionRepository, WAYFARERS);
    assertThat(wayfarers.getEarnedScopeIds()).hasSize(1);
    assertThat(
            wayfarers
                .getP4kValueOrigins()
                .originOf("earned_scope_ids", wayfarers.getEarnedScopeIds()))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aPreview_attestsNoOrigin() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode stewardRow = P4kReducedRecords.row(root, STANDINGS, GUID, GUILD_STEWARD.toString());
    ((ObjectNode) stewardRow.get("minReputation")).put(ENCRYPTED_MARKER, true);
    ObjectNode scopeRow = P4kReducedRecords.row(root, SCOPES, GUID, GUILD_SCOPE.toString());
    ((ObjectNode) scopeRow.get("standingMap")).put(ENCRYPTED_MARKER, true);

    runs.previewWithReport(P4kTestCatalogues.bytes(root));

    ReputationStanding steward = stored(standingRepository, GUILD_STEWARD);
    assertThat(steward.getP4kValueOrigins().originOf("min_reputation", steward.getMinReputation()))
        .isEqualTo(UNENCRYPTED);
    ReputationScope scope = stored(scopeRepository, GUILD_SCOPE);
    assertThat(scope.getP4kValueOrigins().originOf("standing_ids", scope.getStandingIds()))
        .isEqualTo(UNENCRYPTED);
  }

  @Test
  void aCompleteCatalogueWithoutAFaction_stampsItsRow() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, FACTIONS, GUID, DEFENSE_FORCE.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(stored(factionRepository, DEFENSE_FORCE).getP4kDeletedAt()).isNotNull();
    assertThat(stored(factionRepository, WAYFARERS).getP4kDeletedAt()).isNull();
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
   * Maps stored standing ids to the standings' GUIDs, in order.
   *
   * @param ids the standing ids
   * @return their GUIDs
   */
  private List<UUID> standingGuids(List<UUID> ids) {
    return ids.stream()
        .map(id -> standingRepository.findById(id).orElseThrow().getP4kUuid())
        .toList();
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
   * Appends a standing to a scope's ladder, as a copy of the ladder's first link.
   *
   * @param root the catalogue tree
   * @param scope the scope's GUID
   * @param standing the standing's GUID
   */
  private static void addToLadder(ObjectNode root, UUID scope, UUID standing) {
    ObjectNode row = P4kReducedRecords.row(root, SCOPES, GUID, scope.toString());
    ObjectNode map = (ObjectNode) P4kReducedRecords.value(row.get("standingMap"));
    ArrayNode ladder = (ArrayNode) P4kReducedRecords.value(map.get("standings"));
    ladder.add(relink((ObjectNode) ladder.get(0).deepCopy(), standing));
  }

  /**
   * Builds a link to a faction reputation from a faction's context link.
   *
   * @param faction the faction row whose context link is copied
   * @param target the GUID the link names
   * @return the link
   */
  private static ObjectNode factionLink(ObjectNode faction, UUID target) {
    return relink((ObjectNode) faction.get("reputationContextPropertiesUi").deepCopy(), target);
  }

  /**
   * Points a copied link cell at another GUID.
   *
   * @param link the link cell
   * @param target the GUID
   * @return the link
   */
  private static ObjectNode relink(ObjectNode link, UUID target) {
    ObjectNode value = (ObjectNode) P4kReducedRecords.value(link);
    ((ObjectNode) value.get(GUID)).put("value", target.toString());
    return link;
  }
}
