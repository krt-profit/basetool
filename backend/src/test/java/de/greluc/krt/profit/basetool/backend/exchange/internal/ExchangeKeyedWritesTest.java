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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.util.ReflectionUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * What an idempotency key stands for survives a release: the hash of a request stays the same when
 * its records gain an optional field or change their order (REQ-XCH-045, ADR-0503).
 */
class ExchangeKeyedWritesTest {

  private static final String OPERATION = "org-stock/changes";

  /** A repeat across a release must match the hash its first request was kept with. */
  private static final String PINNED =
      "1aebdeeaf51c5730a5ff691bb7e2ed826010036257022e804161161665c28e77";

  private static final String CHANGE_SET =
      """
      {"ops":[
        {"op":"book-in","opId":"op-1","unit":"11111111-1111-1111-1111-111111111111",
         "holder":"holder-ref","material":{"name":"Laranite","uexId":7},
         "location":{"name":"Lorville","uex":{"kind":"CITY","id":3}},
         "quality":500,"stolen":false,"quantity":{"amount":50.5,"unit":"SCU"},
         "note":"Hangar 3",
         "jobOrders":[{"jobOrder":"22222222-2222-2222-2222-222222222222",
                       "quantity":{"amount":2,"unit":"SCU"}}]},
        {"op":"book-out","unit":"11111111-1111-1111-1111-111111111111",
         "entry":"33333333-3333-3333-3333-333333333333","version":4,
         "quantity":{"amount":1,"unit":"SCU"}}],
       "dryRun":false}
      """;

  /** The hash of {@link #EVERY_FIELD}, which moves only when that set gains a field. */
  private static final String PINNED_EVERY_FIELD =
      "e0ae713712271bcd0c8a8aff23ba9b30173a7d8ef7234715ee08c2f3afd1d1b0";

  /** One op with every field any op can carry; only its hash matters, no op is written so. */
  private static final String EVERY_FIELD =
      """
      {"ops":[
        {"opId":"op-1","op":"book-in","unit":"11111111-1111-1111-1111-111111111111",
         "holder":"holder-ref",
         "material":{"guid":"22222222-2222-2222-2222-222222222222","bt":"bt-1",
                     "scRecord":"Laranite_Raw","scGuid":"33333333-3333-3333-3333-333333333333",
                     "uexId":7,"locKey":"items_commodities_laranite","rsiName":"Laranite RSI",
                     "name":"Laranite","nameLocale":"de"},
         "location":{"name":"Lorville","uex":{"kind":"CITY","id":3},
                     "guid":"44444444-4444-4444-4444-444444444444"},
         "quality":500,"stolen":false,"quantity":{"amount":50.5,"unit":"SCU"},
         "note":"Hangar 3","mergeScu":true,
         "jobOrders":[{"jobOrder":"55555555-5555-5555-5555-555555555555",
                       "quantity":{"amount":50.5,"unit":"SCU"}}],
         "missions":[{"mission":"66666666-6666-6666-6666-666666666666",
                      "quantity":{"amount":50.5,"unit":"SCU"}}],
         "entry":"77777777-7777-7777-7777-777777777777","version":4,
         "fromJobOrders":[{"jobOrder":"88888888-8888-8888-8888-888888888888",
                           "quantity":{"amount":50.5,"unit":"SCU"}}],
         "fromMissions":[{"mission":"99999999-9999-9999-9999-999999999999",
                          "quantity":{"amount":50.5,"unit":"SCU"}}],
         "terminal":"Admin - Lorville","proceeds":1200,
         "toUnit":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
         "jobOrder":"bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
         "mission":"cccccccc-cccc-cccc-cccc-cccccccccccc"}],
       "dryRun":false}
      """;

  private final JsonMapper mapper = JsonMapper.builder().build();

  @Test
  void theHashOfAnOrgStockChangeSetIsPinned() {
    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, ops(CHANGE_SET))).isEqualTo(PINNED);
  }

  @Test
  void theHashOfASetWithEveryFieldIsPinned() {
    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, ops(EVERY_FIELD)))
        .isEqualTo(PINNED_EVERY_FIELD);
  }

  @Test
  void theSetWithEveryFieldLeavesNoFieldOut() {
    assertThat(unfilled("op", ops(EVERY_FIELD).getFirst()))
        .as("fields the pinned set leaves out; fill them and pin the hash again")
        .isEmpty();
    assertThat(unfilled("op", ops(CHANGE_SET).getFirst()))
        .contains("op.toUnit", "op.missions", "op.material.guid", "op.location.guid");
  }

  @Test
  void anAddedOptionalFieldLeavesTheHashAsItWas() {
    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, new Extended(null, "50", null)))
        .isEqualTo(ExchangeKeyedWrites.hashOf(OPERATION, new Plain("50", null)));
  }

  @Test
  void theOrderOfTheComponentsLeavesTheHashAsItWas() {
    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, new Reordered("Hangar 3", "50")))
        .isEqualTo(ExchangeKeyedWrites.hashOf(OPERATION, new Plain("50", "Hangar 3")));
  }

  @Test
  void anotherValueOrAnotherOperationHashesApart() {
    String hash = ExchangeKeyedWrites.hashOf(OPERATION, new Plain("50", null));

    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, new Plain("51", null))).isNotEqualTo(hash);
    assertThat(ExchangeKeyedWrites.hashOf(OPERATION, new Plain("50", ""))).isNotEqualTo(hash);
    assertThat(ExchangeKeyedWrites.hashOf("other", new Plain("50", null))).isNotEqualTo(hash);
  }

  @Test
  void aBuiltRowIsNewSoItsInsertNeedsNoReadFirst() {
    assertThat(ExchangeKeyedWrite.builder().id(UUID.randomUUID()).build().isNew()).isTrue();
  }

  private @NotNull List<ExchangeOrgStockChangeSet.Op> ops(@NotNull String changeSet) {
    return mapper.readValue(changeSet, ExchangeOrgStockChangeSet.class).ops();
  }

  /**
   * Lists the components of a record that hold nothing, those of the records inside it included.
   *
   * @param path the record's path
   * @param value the record
   * @return the paths of the components that are {@code null} or an empty list
   */
  private static @NotNull List<String> unfilled(@NotNull String path, @NotNull Record value) {
    List<String> paths = new ArrayList<>();
    for (RecordComponent component : value.getClass().getRecordComponents()) {
      String name = path + "." + component.getName();
      Object held = ReflectionUtils.invokeMethod(component.getAccessor(), value);
      if (held == null || held instanceof List<?> none && none.isEmpty()) {
        paths.add(name);
      } else if (held instanceof Record nested) {
        paths.addAll(unfilled(name, nested));
      } else if (held instanceof List<?> lines) {
        lines.forEach(line -> paths.addAll(unfilled(name, (Record) line)));
      }
    }
    return paths;
  }

  /** A request as one release knows it. */
  private record Plain(@NotNull String amount, @Nullable String note) {}

  /** The same request in a release that knows one more optional field. */
  private record Extended(@Nullable String guid, @NotNull String amount, @Nullable String note) {}

  /** The same request in a release that lists its fields in another order. */
  private record Reordered(@Nullable String note, @NotNull String amount) {}
}
