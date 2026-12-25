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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.LOADOUTS;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.NOSE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.TAIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * The member's loadouts as a snapshot and a change feed, relayed from the ingest gateway
 * (REQ-LXCH-003). Writes commit, because the feed reads only finished transactions.
 */
@SpringBootTest
class ExchangeLoadoutControllerTest {

  private static final String PAGE_SCHEMA = "page.schema.json#/$defs/loadoutPage";

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private ShareCodes shareCodes;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meterRegistry;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID other;
  private UUID ship;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures seed =
        HangarFixtures.of(context).withTag("Lx" + UUID.randomUUID()).withCommitted(committed);
    member = seed.member("loadout-member").getId();
    other = seed.member("loadout-other").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void theSnapshotHoldsWhatIsStored_withAStatusPerEntry() throws Exception {
    UUID escort = loadout(member, ship, "Escort");
    commands.saveEquipment(
        member,
        escort,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(NOSE, stage.gun, Acquisition.PLEDGE, null, null),
                new SlotEntryRequest(TAIL, null, null, null, null)),
            stage.paint,
            List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP))));
    commands.changeActive(member, ship, new ActiveLoadoutRequest(escort, 0L));
    jdbc.update("UPDATE game_item SET p4k_hidden_at = now() WHERE id = ?", stage.paint);
    UUID loaner = stage.ship(member, true);
    UUID plain = loadout(member, loaner, "Plain");
    loadout(other, stage.ship(other, false), "Foreign");

    String body =
        read(get(LOADOUTS))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(PAGE_SCHEMA, body, LOADOUTS);
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].loadoutId"))
        .containsExactlyInAnyOrder(escort.toString(), plain.toString());
    Map<String, Object> full = entry(body, escort);
    assertThat(full)
        .containsEntry("shipId", ship.toString())
        .containsEntry("name", "Escort")
        .containsEntry("version", 0)
        .containsEntry("slotsVersion", 1)
        .containsEntry("activeVersion", 1)
        .containsEntry("active", true)
        .containsEntry("shared", false)
        .containsEntry("dormant", false)
        .containsEntry("paint", Map.of("itemBt", stage.paint.toString(), "status", "ITEM_RETIRED"))
        .containsEntry("assignments", List.of(Map.of("slot", NOSE, "assignment", "OWN_GROUP")))
        .containsEntry("notes", Map.of("count", 0, "revision", noRevision(body, escort)))
        .doesNotContainKeys("loanerId", "erkulUrl", "externalId", "shareCode");
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, path(escort) + ".slots[*]"))
        .containsExactly(
            Map.of(
                "slot",
                NOSE,
                "itemBt",
                stage.gun.toString(),
                "acquisition",
                "PLEDGE",
                "status",
                "FITS"),
            Map.of("slot", TAIL, "status", "FITS"));
    assertThat(entry(body, plain))
        .containsEntry("loanerId", loaner.toString())
        .containsEntry("slots", List.of())
        .containsEntry("assignments", List.of())
        .containsEntry("active", false)
        .doesNotContainKeys("shipId", "paint");
  }

  @Test
  void aDormantLoadout_hasNoStatus() throws Exception {
    UUID sleeping = loadout(member, ship, "Sleeping");
    commands.saveEquipment(
        member,
        sleeping,
        new LoadoutEquipmentRequest(
            0L,
            List.of(new SlotEntryRequest(NOSE, stage.gun, null, null, null)),
            stage.paint,
            List.of()));
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", stage.type);

    String body = read(get(LOADOUTS)).andReturn().getResponse().getContentAsString();

    ExchangePublishedSchemas.assertMatches(PAGE_SCHEMA, body, LOADOUTS);
    assertThat(entry(body, sleeping))
        .containsEntry("dormant", true)
        .containsEntry("paint", Map.of("itemBt", stage.paint.toString()));
    assertThat(JsonPath.<List<Object>>read(body, path(sleeping) + ".slots[*].status")).isEmpty();
  }

  @Test
  void theIdOfTheCallingInstallation_isTheOnlyOneNamed() throws Exception {
    UUID linked = loadout(member, ship, "Linked");
    UUID elsewhere = loadout(member, ship, "Elsewhere");
    stage.link(member, linked, "vk-1");
    stage.linkElsewhere(member, elsewhere, "vk-9");

    String body = read(get(LOADOUTS)).andReturn().getResponse().getContentAsString();

    assertThat(entry(body, linked)).containsEntry("externalId", "vk-1");
    assertThat(entry(body, elsewhere)).doesNotContainKey("externalId");
  }

  @Test
  void aClientWithoutTheNotes_findsNoDifferenceBetweenALoadoutWithAndWithoutThem()
      throws Exception {
    UUID loadout = loadout(member, ship, "Noted");
    String before = withoutNotes(get(LOADOUTS));
    String cursor = JsonPath.read(before, "$.nextCursor");
    String start = cursor(get(LOADOUTS));

    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, 'x', 'y')",
        UUID.randomUUID(),
        loadout);

    assertThat(JsonPath.<List<Object>>read(withoutNotes(get(LOADOUTS)), "$.items"))
        .isEqualTo(JsonPath.<List<Object>>read(before, "$.items"));
    assertThat(JsonPath.<List<Object>>read(before, "$.items[*].notes")).isEmpty();
    assertThat(
            JsonPath.<List<Object>>read(
                withoutNotes(get(LOADOUTS).param("cursor", cursor)), "$.items"))
        .isEmpty();
    read(get(LOADOUTS).param("cursor", start))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].notes.count").value(1));
  }

  @Test
  void aShareIsSeenByEveryReader_andItsCodeOnlyWithTheRightToShare() throws Exception {
    UUID shared = loadout(member, ship, "Shared");
    String code =
        transactions.execute(
            _ -> shareCodes.share(new ShareTarget(ShareKind.LOADOUT, shared), member).value());

    read(get(LOADOUTS))
        .andExpect(jsonPath("$.items[0].shared").value(true))
        .andExpect(jsonPath("$.items[0].shareCode").value(code));
    mockMvc
        .perform(stage.relayedWithout(get(LOADOUTS), member, ExchangeCapability.LOADOUTS_SHARE))
        .andExpect(jsonPath("$.items[0].shared").value(true))
        .andExpect(jsonPath("$.items[0].shareCode").doesNotExist());
  }

  @Test
  void theFeedBringsAChangedLoadout_andATombstoneForADeletedOne() throws Exception {
    UUID kept = loadout(member, ship, "Kept");
    UUID gone = loadout(member, ship, "Gone");
    String cursor = cursor(get(LOADOUTS));

    commands.saveEquipment(
        member,
        kept,
        new LoadoutEquipmentRequest(
            0L, List.of(new SlotEntryRequest(NOSE, stage.gun, null, null, null)), null, List.of()));
    commands.delete(member, gone);

    String body =
        read(get(LOADOUTS).param("cursor", cursor))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    ExchangePublishedSchemas.assertMatches(PAGE_SCHEMA, body, LOADOUTS);
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].loadoutId"))
        .containsExactly(kept.toString());
    assertThat(JsonPath.<List<String>>read(body, "$.removed[*].key"))
        .containsExactly(gone.toString());
  }

  @Test
  void aPatchChangeThatClearsAnActiveMark_andOneThatTakesAShip_areNamed() throws Exception {
    UUID cleared = loadout(member, ship, "Cleared");
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cleared, 0L));
    UUID wiped = stage.ship(member, false);
    UUID taken = loadout(member, wiped, "Taken");
    String cursor = cursor(get(LOADOUTS));
    UUID patchChange = UUID.randomUUID();

    transactions.executeWithoutResult(_ -> {
      jdbc.queryForObject(
          "SELECT set_config('basetool.change_source', ?, TRUE)",
          String.class,
          "system|||" + patchChange);
      jdbc.update(
          "UPDATE ship_active_loadout SET loadout_id = NULL, marked_at = NULL,"
              + " version = version + 1 WHERE ship_id = ?",
          ship);
      jdbc.update("DELETE FROM ship WHERE id = ?", wiped);
    });

    read(get(LOADOUTS).param("cursor", cursor))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loadoutId").value(cleared.toString()))
        .andExpect(jsonPath("$.items[0].active").value(false))
        .andExpect(jsonPath("$.removed.length()").value(1))
        .andExpect(jsonPath("$.removed[0].key").value(taken.toString()))
        .andExpect(jsonPath("$.removed[0].removedBy.patchChange.id").value(patchChange.toString()));
  }

  @Test
  void aSnapshotPagesByLoadout_andEndsAtTheFeed() throws Exception {
    for (int i = 0; i < 4; i++) {
      loadout(member, ship, "Page " + i);
    }

    String first =
        read(get(LOADOUTS).param("limit", "2"))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.hasMore").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String second =
        read(get(LOADOUTS)
                .param("limit", "2")
                .param("cursor", JsonPath.<String>read(first, "$.nextCursor")))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.hasMore").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(JsonPath.<String>read(second, "$.nextCursor")).startsWith("f1.");
    assertThat(JsonPath.<List<String>>read(second, "$.items[*].loadoutId"))
        .doesNotContainAnyElementsOf(JsonPath.<List<String>>read(first, "$.items[*].loadoutId"));
  }

  @Test
  void aPageHoldsAtMostAHundredLoadouts_whateverTheClientAsksFor() throws Exception {
    IntStream.range(0, 11)
        .mapToObj(_ -> stage.ship(member, false))
        .forEach(id ->
            jdbc.update(
                "INSERT INTO ship_loadout (id, ship_id, place, name)"
                    + " SELECT gen_random_uuid(), ?, n, 'L' || n FROM generate_series(1, 10) n",
                id));

    read(get(LOADOUTS).param("limit", "1000"))
        .andExpect(jsonPath("$.items.length()").value(100))
        .andExpect(jsonPath("$.hasMore").value(true));
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheLoadouts() throws Exception {
    loadout(member, ship, "One");
    read(get(LOADOUTS));
    long one = StatementCounter.preparedBy(() -> read(get(LOADOUTS)));
    for (int i = 0; i < 5; i++) {
      loadout(member, stage.ship(member, i % 2 == 0), "More");
    }

    assertThat(StatementCounter.preparedBy(() -> read(get(LOADOUTS)))).isEqualTo(one);
  }

  @Test
  void eachPageCountsAsAReadOfTheClient() throws Exception {
    read(get(LOADOUTS));
    read(get(LOADOUTS).param("cursor", cursor(get(LOADOUTS))));

    Counter reads =
        meterRegistry.counter(
            ExchangeMetricNames.EXCHANGE_HANGAR_READS,
            MetricNames.TAG_CLIENT_ID,
            stage.client,
            ExchangeMetricNames.TAG_ROUTE,
            "loadouts");
    assertThat(reads.count()).isEqualTo(3);
  }

  @Test
  void theResolvedView_showsEverySlotWithThePartThatCounts() throws Exception {
    UUID escort = loadout(member, ship, "Escort");
    commands.saveEquipment(
        member,
        escort,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(NOSE, stage.gun, Acquisition.PLEDGE, null, null),
                new SlotEntryRequest(TAIL, stage.otherGun, null, null, null)),
            stage.paint,
            List.of(new SlotAssignmentDto(TAIL, WeaponAssignment.OWN_GROUP))));
    jdbc.update("UPDATE game_item SET p4k_hidden_at = now() WHERE id = ?", stage.otherGun);

    String body =
        read(get(LOADOUTS + "/{id}/resolved", escort))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches("resolved-loadout.schema.json", body, LOADOUTS);
    assertThat(JsonPath.<Map<String, Object>>read(body, "$"))
        .containsEntry("loadoutId", escort.toString())
        .containsEntry("shipId", ship.toString())
        .containsEntry("slotsVersion", 1)
        .containsEntry("paint", Map.of("itemBt", stage.paint.toString(), "status", "FITS"))
        .doesNotContainKey("loanerId");
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.slots"))
        .containsExactly(
            Map.of(
                "slot",
                NOSE,
                "slotKind",
                "WEAPON_GUN",
                "positions",
                List.of("NOSE"),
                "minSize",
                2,
                "maxSize",
                2,
                "fixed",
                false,
                "settable",
                true,
                "itemBt",
                stage.gun.toString(),
                "unknownPart",
                false,
                "memberSet",
                true),
            Map.of(
                "slot",
                TAIL,
                "slotKind",
                "WEAPON_GUN",
                "positions",
                List.of(),
                "minSize",
                2,
                "maxSize",
                2,
                "fixed",
                false,
                "settable",
                true,
                "unknownPart",
                false,
                "memberSet",
                false,
                "standIn",
                "PART_RETIRED"));
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.weaponGroups"))
        .containsExactly(
            Map.of("firedBy", "PILOT", "slots", List.of(NOSE)),
            Map.of("firedBy", "OWN_GROUP", "slots", List.of(TAIL)));
  }

  @Test
  void aForeignLoadout_andAnUnknownOne_areBothNotFound() throws Exception {
    UUID foreign = loadout(other, stage.ship(other, false), "Foreign");

    String hidden =
        read(get(LOADOUTS + "/{id}/resolved", foreign))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String missing =
        read(get(LOADOUTS + "/{id}/resolved", UUID.randomUUID()))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(JsonPath.<String>read(hidden, "$.code"))
        .isEqualTo("NOT_FOUND")
        .isEqualTo(JsonPath.read(missing, "$.code"));
    assertThat(JsonPath.<String>read(hidden, "$.detail"))
        .isEqualTo(JsonPath.read(missing, "$.detail"));
  }

  @Test
  void aDormantLoadout_hasNoResolvedView() throws Exception {
    UUID sleeping = loadout(member, ship, "Sleeping");
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", stage.type);

    read(get(LOADOUTS + "/{id}/resolved", sleeping))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOADOUT_DORMANT"));
  }

  @Test
  void withoutTheReadCapability_theResolvedViewIsRefused() throws Exception {
    mockMvc
        .perform(
            stage.relayedWithout(
                get(LOADOUTS + "/{id}/resolved", loadout(member, ship, "Escort")),
                member,
                ExchangeCapability.LOADOUTS_READ))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @Test
  void withoutTheReadCapability_theRouteIsRefused() throws Exception {
    mockMvc
        .perform(stage.relayedWithout(get(LOADOUTS), member, ExchangeCapability.LOADOUTS_READ))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  private @NotNull UUID loadout(@NotNull UUID owner, @NotNull UUID on, @NotNull String name) {
    return commands.create(owner, on, new LoadoutCreateRequest(name, null)).id();
  }

  private @NotNull ResultActions read(@NotNull MockHttpServletRequestBuilder request)
      throws Exception {
    return mockMvc.perform(stage.relayed(request, member));
  }

  private @NotNull String withoutNotes(@NotNull MockHttpServletRequestBuilder request)
      throws Exception {
    return mockMvc
        .perform(stage.relayedWithout(request, member, ExchangeCapability.LOADOUTS_NOTES))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private @NotNull String cursor(@NotNull MockHttpServletRequestBuilder request) throws Exception {
    return JsonPath.read(
        read(request).andReturn().getResponse().getContentAsString(), "$.nextCursor");
  }

  private static @NotNull String path(@NotNull UUID loadout) {
    return "$.items[?(@.loadoutId == '" + loadout + "')]";
  }

  private static @NotNull Map<String, Object> entry(@NotNull String body, @NotNull UUID loadout) {
    return JsonPath.<List<Map<String, Object>>>read(body, path(loadout)).getFirst();
  }

  private static @Nullable Object noRevision(@NotNull String body, @NotNull UUID loadout) {
    return JsonPath.<List<Object>>read(body, path(loadout) + ".notes.revision").getFirst();
  }
}
