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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeJournalRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMassChangeService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The private notes of a member's loadouts, relayed from the ingest gateway (REQ-LXCH-007,
 * REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutNoteControllerTest {

  private static final String TEXT = "Keep this between us";
  private static final String FIRST = "$.results[0]";
  private static final long SPAN_SECONDS = 3600;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private ExchangeMassChangeService massChangeService;
  @Autowired private ExchangeJournalRepository journal;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID other;
  private UUID escort;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures seed =
        HangarFixtures.of(context).withTag("Ln" + UUID.randomUUID()).withCommitted(committed);
    member = seed.member("note-writer").getId();
    other = seed.member("note-bystander").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    escort = loadout(member);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void theNotesOfOneLoadout_areAnsweredWithTheirVersions_goneSlotsIncluded() throws Exception {
    UUID onNose = note(escort, NOSE);
    note(escort, TAIL);
    jdbc.update(
        "DELETE FROM ship_type_loadout_port WHERE ship_type_id = ? AND name = ?", stage.type, TAIL);

    String answer =
        read(escort)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.loadoutId").value(escort.toString()))
            .andExpect(jsonPath("$.notes.length()").value(2))
            .andExpect(jsonPath("$.notes[0].noteId").value(onNose.toString()))
            .andExpect(jsonPath("$.notes[0].text").value(TEXT))
            .andExpect(jsonPath("$.notes[0].version").value(0))
            .andExpect(jsonPath("$.notes[0].slotGone").value(false))
            .andExpect(jsonPath("$.notes[1].slotGone").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    ExchangePublishedSchemas.assertMatches("loadout-notes.schema.json", answer, "the notes");
  }

  @Test
  void aForeignAndAnUnknownLoadout_answerAlike() throws Exception {
    UUID foreign = loadout(other);

    for (UUID id : List.of(foreign, UUID.randomUUID())) {
      read(id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
      send(id, add(NOSE, TEXT), false)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    assertThat(texts(foreign)).isEmpty();
  }

  @Test
  void withoutTheNotesCapability_bothRoutesAreRefused() throws Exception {
    mockMvc
        .perform(
            stage.relayedWithout(
                get(LOADOUTS + "/" + escort + "/notes"), member, ExchangeCapability.LOADOUTS_NOTES))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
    mockMvc
        .perform(
            stage.relayedWithout(
                post(LOADOUTS + "/" + escort + "/notes/changes")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"ops\":[" + add(NOSE, TEXT) + "]}"),
                member,
                ExchangeCapability.LOADOUTS_NOTES))
        .andExpect(status().isForbidden());
  }

  @Test
  void aNoteOnSlotWithoutEntry_isWrittenChangedAndDeleted() throws Exception {
    applied(add("NOSE", TEXT));
    UUID id = idOn(NOSE);
    assertThat(texts(escort)).containsExactly(TEXT);

    applied(change(id, 0, "Changed"));
    assertThat(texts(escort)).containsExactly("Changed");

    send(escort, change(id, 1, "Changed"), false).andExpect(jsonPath("$.unchanged").value(1));
    applied(delete(id, 1));
    assertThat(texts(escort)).isEmpty();
  }

  @Test
  void aStaleVersion_aSecondNoteOnTheSlot_andAnUnknownNote_areRefused() throws Exception {
    UUID id = note(escort, NOSE);
    UUID elsewhere = note(loadout(member), NOSE);

    refused(change(id, 7, "Late"), "rejected", "VERSION_CONFLICT");
    refused(delete(id, 7), "rejected", "VERSION_CONFLICT");
    refused(add(NOSE, "Second"), "rejected", "VERSION_CONFLICT");
    refused(delete(UUID.randomUUID(), 0), "unmatched", "UNMATCHED");
    refused(change(elsewhere, 0, "Wrong loadout"), "unmatched", "UNMATCHED");
    assertThat(texts(escort)).containsExactly(TEXT);
  }

  @Test
  void aLongText_andAnUnknownSlot_refuseTheirOpOnly() throws Exception {
    send(
            escort,
            add(NOSE, "x".repeat(2001)) + "," + add("cargo", TEXT) + "," + add(TAIL, TEXT),
            false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath(FIRST + ".reason").value("NOTE_TOO_LONG"))
        .andExpect(jsonPath("$.results[1].reason").value("SLOT_NOT_OFFERED"))
        .andExpect(jsonPath("$.results[1].slots[0]").value("cargo"));
    assertThat(texts(escort)).containsExactly(TEXT);
  }

  @Test
  void anIncompleteOp_refusesTheSet() throws Exception {
    send(escort, add(NOSE, TEXT) + ",{\"op\":\"set\",\"text\":\"Nowhere\"}", false)
        .andExpect(status().isBadRequest());
    assertThat(texts(escort)).isEmpty();
  }

  @Test
  void aDryRun_answersAsTheWrite_andLeavesNothing() throws Exception {
    send(escort, add(NOSE, TEXT) + "," + add("nose", "Second"), true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.results[0].reason").value("VERSION_CONFLICT"));
    assertThat(texts(escort)).isEmpty();
    assertThat(journaled()).isEmpty();
  }

  @Test
  void aWrittenAndDeletedNote_leavesItsTextNowhere_andNoAuditRow() throws Exception {
    long audited = auditRows();
    applied(add(NOSE, TEXT));
    applied(delete(idOn(NOSE), 0));

    assertThat(journaled())
        .containsExactlyInAnyOrder("LOADOUT_NOTE_SET false", "LOADOUT_NOTE_DELETE true");
    assertThat(auditRows()).isEqualTo(audited);
    List<String> columns =
        jdbc.queryForList(
            """
            SELECT c.table_name || '|' || c.column_name FROM information_schema.columns c
            JOIN information_schema.tables t USING (table_schema, table_name)
            WHERE c.table_schema = current_schema() AND t.table_type = 'BASE TABLE'
              AND c.data_type IN ('text', 'character varying', 'jsonb', 'json')
            """,
            String.class);
    assertThat(columns).isNotEmpty();
    assertThat(columns)
        .allSatisfy(column -> {
          String[] name = column.split("\\|", -1);
          assertThat(
                  jdbc.queryForObject(
                      "SELECT count(*) FROM \"%s\" WHERE \"%s\"::text LIKE ?"
                          .formatted(name[0], name[1]),
                      Long.class,
                      "%" + TEXT + "%"))
              .as(column)
              .isZero();
        });
  }

  @Test
  void anUndo_leavesNotesAlone_andNoAdminQueryCountsThem() throws Exception {
    applied(add(NOSE, TEXT));

    var undone = undoService.undo(member, stage.client, since());

    assertThat(undone.restored()).isZero();
    assertThat(undone.skipped()).isEmpty();
    assertThat(texts(escort)).containsExactly(TEXT);
    assertThat(journal.countUndoable(stage.client, since(), null, null)).isZero();
    assertThat(journal.findUndoableMembers(stage.client, since(), null, null)).isEmpty();
    assertThat(journal.countUndoableByInstallation(stage.client, since())).isEmpty();
  }

  @Test
  void deletingManyNotes_isHeld_andAppliesOnceConfirmed_withoutAnAuditRow() throws Exception {
    List<UUID> ids = IntStream.range(0, 5).mapToObj(_ -> note(loadout(member), NOSE)).toList();
    UUID onNose = note(escort, NOSE);
    UUID onTail = note(escort, TAIL);
    assertThat(ids).hasSize(5);
    committedDeletes(ids.subList(0, 3));
    String deletes = delete(onNose, 0) + "," + delete(onTail, 0);

    send(escort, deletes, false)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"));
    assertThat(texts(escort)).hasSize(2);
    long audited = auditRows();

    stage.installation(member);
    var confirmed =
        massChangeService.confirm(
            member,
            new ConnectedAppMassChangeRequestDto(
                stage.client,
                ExchangeLoadoutStage.KEY,
                "loadout-notes",
                "{\"loadoutId\":\"" + escort + "\",\"ops\":[" + deletes + "]}",
                Instant.now()));

    assertThat(confirmed.applied()).isEqualTo(2);
    assertThat(texts(escort)).isEmpty();
    assertThat(auditRows()).isEqualTo(audited);
  }

  @Test
  void anOpsTextForm_carriesNoText() {
    assertThat(new ExchangeLoadoutNoteChangeSet.Op(null, "set", NOSE, null, null, TEXT))
        .asString()
        .doesNotContain(TEXT);
  }

  private void committedDeletes(@NotNull List<UUID> ids) throws Exception {
    for (UUID id : ids) {
      UUID loadout =
          jdbc.queryForObject(
              "SELECT loadout_id FROM ship_loadout_note WHERE id = ?", UUID.class, id);
      send(loadout, delete(id, 0), false).andExpect(jsonPath("$.applied").value(1));
    }
  }

  private void applied(@NotNull String op) throws Exception {
    send(escort, op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.results").isEmpty());
  }

  private void refused(@NotNull String op, @NotNull String result, @NotNull String reason)
      throws Exception {
    send(escort, op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0))
        .andExpect(jsonPath(FIRST + ".result").value(result))
        .andExpect(jsonPath(FIRST + ".reason").value(reason));
  }

  private @NotNull ResultActions read(@NotNull UUID loadout) throws Exception {
    return mockMvc.perform(stage.relayed(get(LOADOUTS + "/" + loadout + "/notes"), member));
  }

  private @NotNull ResultActions send(@NotNull UUID loadout, @NotNull String ops, boolean dryRun)
      throws Exception {
    return mockMvc.perform(
        stage.relayed(
            post(LOADOUTS + "/" + loadout + "/notes/changes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ops\":[" + ops + "],\"dryRun\":" + dryRun + "}"),
            member));
  }

  private static @NotNull String add(@NotNull String slot, @NotNull String text) {
    return "{\"op\":\"set\",\"slot\":\"%s\",\"text\":\"%s\"}".formatted(slot, text);
  }

  private static @NotNull String change(@NotNull UUID note, long version, @NotNull String text) {
    return "{\"op\":\"set\",\"noteId\":\"%s\",\"version\":%d,\"text\":\"%s\"}"
        .formatted(note, version, text);
  }

  private static @NotNull String delete(@NotNull UUID note, long version) {
    return "{\"op\":\"delete\",\"noteId\":\"%s\",\"version\":%d}".formatted(note, version);
  }

  private @NotNull UUID loadout(@NotNull UUID owner) {
    return commands
        .create(owner, stage.ship(owner, false), new LoadoutCreateRequest("Escort", null))
        .id();
  }

  private @NotNull UUID note(@NotNull UUID loadout, @NotNull String slot) {
    return notes.create(member, loadout, new LoadoutNoteCreateRequest(slot, TEXT)).id();
  }

  private UUID idOn(@NotNull String slot) {
    return jdbc.queryForObject(
        "SELECT id FROM ship_loadout_note WHERE loadout_id = ? AND slot_path = ?",
        UUID.class,
        escort,
        slot);
  }

  private @NotNull List<String> texts(@NotNull UUID loadout) {
    return jdbc.queryForList(
        "SELECT note FROM ship_loadout_note WHERE loadout_id = ? ORDER BY slot_path",
        String.class,
        loadout);
  }

  private @NotNull List<String> journaled() {
    return jdbc.queryForList(
        "SELECT action || ' ' || removal FROM exchange_journal WHERE user_id = ?",
        String.class,
        member);
  }

  private long auditRows() {
    Long rows = jdbc.queryForObject("SELECT count(*) FROM audit_event", Long.class);
    return rows == null ? 0 : rows;
  }

  private static @NotNull Instant since() {
    return Instant.now().minusSeconds(SPAN_SECONDS);
  }
}
