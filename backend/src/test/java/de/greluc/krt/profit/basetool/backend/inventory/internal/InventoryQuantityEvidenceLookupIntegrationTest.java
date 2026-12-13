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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The restore path's quantity-evidence lookup finds the same rows as its contract states and reads
 * them through the provenance GIN index and the primary key, never through a whole-table scan.
 */
@SpringBootTest
@Transactional
class InventoryQuantityEvidenceLookupIntegrationTest {

  private static final String PROVENANCE_INDEX = "idx_inventory_item_quantity_provenance";
  private static final String PRIMARY_KEY = "inventory_item_pkey";

  /** Rows that make a full read of the table cost more than any index probe of the lookup. */
  private static final int FILLER_ROWS = 2000;

  @Autowired private InventoryItemRepository rows;
  @Autowired private UserRepository users;
  @Autowired private JdbcTemplate jdbc;

  private UUID holder;
  private UUID material;
  private UUID location;
  private int nextQuality;

  @BeforeEach
  void setUp() {
    jdbc.execute("SET LOCAL enable_seqscan = off");
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("evidence-" + UUID.randomUUID());
    user.setDisplayName("Evidence holder");
    holder = users.saveAndFlush(user).getId();
    material = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,
                              is_job_order, is_visible, source_systems)
        VALUES (?, ?, 'NO_REFINE', 'SCU', false, false, true, 'UEX_ONLY')
        """,
        material,
        "evidence-" + material);
    location = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, location, "evidence-" + location);
    populatedTable();
  }

  /**
   * Fills {@code inventory_item} with {@link #FILLER_ROWS} rows of the fixture's holder and
   * analyzes it, so the planner costs the lookup on the statistics of a populated table. On the
   * near-empty statistics of a fresh test database it prefers a full primary-key scan to every
   * index probe.
   */
  private void populatedTable() {
    jdbc.update(
        """
        INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,
                                    personal, stolen, quantity_provenance)
        SELECT gen_random_uuid(), ?, ?, ?, g % 1000, 3, true, false,
               CASE g % 10
                 WHEN 0 THEN '[]'::jsonb
                 WHEN 1 THEN jsonb_build_array(jsonb_build_object(
                   'journalReference', gen_random_uuid()::text, 'fromQuanta', 0, 'toQuanta', 3000))
                 ELSE jsonb_build_array(jsonb_build_object(
                   'origin', gen_random_uuid()::text, 'fromQuanta', 0, 'toQuanta', 3000))
               END
        FROM generate_series(1, ?) g
        """,
        holder, material, location, FILLER_ROWS);
    jdbc.execute("ANALYZE inventory_item");
  }

  @Test
  void anOverlappingOriginIsFoundThroughTheProvenanceIndex() {
    UUID origin = UUID.randomUUID();
    UUID row = row(parts(fragment("origin", origin, 0, 3000)), 3.0);
    row(parts(fragment("origin", UUID.randomUUID(), 0, 3000)), 3.0);
    long before = scans(PROVENANCE_INDEX);

    List<UUID> found =
        rows.findQuantityEvidenceRowIds(parts(fragment("origin", origin, 1000, 2000)));

    assertThat(scans(PROVENANCE_INDEX)).isGreaterThan(before);
    assertThat(found).containsExactly(row);
  }

  @Test
  void anOverlappingJournalReferenceIsFoundThroughTheProvenanceIndex() {
    UUID reference = UUID.randomUUID();
    UUID row = row(parts(fragment("journalReference", reference, 500, 1500)), 1.0);
    long before = scans(PROVENANCE_INDEX);

    List<UUID> found =
        rows.findQuantityEvidenceRowIds(parts(fragment("journalReference", reference, 0, 1000)));

    assertThat(scans(PROVENANCE_INDEX)).isGreaterThan(before);
    assertThat(found).containsExactly(row);
  }

  @Test
  void aTouchingButDisjointIntervalIsNoProof() {
    UUID origin = UUID.randomUUID();
    row(parts(fragment("origin", origin, 0, 3000)), 3.0);

    assertThat(rows.findQuantityEvidenceRowIds(parts(fragment("origin", origin, 3000, 4000))))
        .isEmpty();
  }

  @Test
  void anEmptyRowNamedByItsOwnIdIsFoundThroughThePrimaryKeyAlone() {
    UUID empty = row("[]", 2.0);
    row("[]", 2.0);
    row("[]", 2.0);
    long scansBefore = scans(PRIMARY_KEY);
    long entriesBefore = entriesReturned(PRIMARY_KEY);

    List<UUID> found = rows.findQuantityEvidenceRowIds(parts(fragment("origin", empty, 0, 1000)));

    assertThat(scans(PRIMARY_KEY)).isGreaterThan(scansBefore);
    assertThat(entriesReturned(PRIMARY_KEY) - entriesBefore).isEqualTo(1L);
    assertThat(found).containsExactly(empty);
  }

  @Test
  void anEmptyRowIsNoProofBeyondItsStoredAmount() {
    UUID empty = row("[]", 2.0);

    assertThat(rows.findQuantityEvidenceRowIds(parts(fragment("origin", empty, 2000, 3000))))
        .isEmpty();
  }

  @Test
  void anOriginThatIsNoUuidMatchesNoRowInsteadOfFailing() {
    UUID empty = row("[]", 2.0);
    String notUuid = "{\"origin\": \"not-a-uuid\", \"fromQuanta\": 0, \"toQuanta\": 1000}";
    String upperCase =
        "{\"origin\": \""
            + empty.toString().toUpperCase(Locale.ROOT)
            + "\","
            + " \"fromQuanta\": 0, \"toQuanta\": 1000}";

    assertThat(rows.findQuantityEvidenceRowIds(parts(notUuid, upperCase))).isEmpty();
  }

  @Test
  void everyArmContributesOnceInIdOrder() {
    UUID origin = UUID.randomUUID();
    UUID explicit = row(parts(fragment("origin", origin, 0, 3000)), 3.0);
    UUID empty = row("[]", 2.0);

    List<UUID> found =
        rows.findQuantityEvidenceRowIds(
            parts(
                fragment("origin", origin, 0, 1000),
                fragment("origin", origin, 2000, 3000),
                fragment("origin", empty, 0, 1000)));

    assertThat(found)
        .containsExactlyElementsOf(
            Stream.of(explicit, empty).sorted(Comparator.comparing(UUID::toString)).toList());
  }

  /** Stores one row of the fixture's lot family with the given stored composition. */
  private @NotNull UUID row(@NotNull String provenance, double amount) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,
                                    personal, stolen, quantity_provenance)
        VALUES (?, ?, ?, ?, ?, ?, true, false, CAST(? AS jsonb))
        """,
        id,
        holder,
        material,
        location,
        nextQuality++,
        amount,
        provenance);
    return id;
  }

  /** Encodes one three-field evidence part with the given identity key. */
  private static @NotNull String fragment(
      @NotNull String key, @NotNull UUID identity, long fromQuanta, long toQuanta) {
    return "{\"%s\": \"%s\", \"fromQuanta\": %d, \"toQuanta\": %d}"
        .formatted(key, identity, fromQuanta, toQuanta);
  }

  /** Wraps encoded parts into a JSON array, as the lookup takes them and a row stores them. */
  private static @NotNull String parts(@NotNull String... parts) {
    return "[" + String.join(", ", parts) + "]";
  }

  /** Reads the index scans this transaction has started on the named index. */
  private long scans(@NotNull String index) {
    return count("pg_stat_get_xact_numscans", index);
  }

  /** Reads the index entries this transaction's scans have returned from the named index. */
  private long entriesReturned(@NotNull String index) {
    return count("pg_stat_get_xact_tuples_returned", index);
  }

  /** Reads one per-transaction statistic of the named index. */
  private long count(@NotNull String function, @NotNull String index) {
    Long value =
        jdbc.queryForObject("SELECT " + function + "(CAST(? AS regclass))", Long.class, index);
    return value == null ? 0L : value;
  }
}
