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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Actor;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Expected;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Loadout;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.context.WebApplicationContext;

/**
 * Random writes of a member and a client to one ship's loadouts, then random undos, each compared
 * with {@link ExchangeLoadoutUndoModel} (REQ-LXCH-008). A seed always makes the same writes. Writes
 * commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoRandomTest {

  private static final int SCENARIOS = 100;
  private static final int MAX_RUNS = 3;
  private static final int MAX_RUN_WRITES = 3;
  private static final int REPORTED = 5;
  private static final List<String> NAMES = List.of("Ada", "Bo", "Cy", "Di", "Ed");
  private static final String RESTORED = "restored";

  @Autowired private WebApplicationContext context;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private ExchangeLoadoutStage stage;

  /** How often an undo ended with each reason, or restored something. */
  private final Map<String, Integer> outcomes = new TreeMap<>();

  @BeforeEach
  void setUp() {
    stage = new ExchangeLoadoutStage(context, committed);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void everyUndo_endsAsTheSpecificationSays() throws Exception {
    List<String> wrong = new ArrayList<>();
    for (int seed = 0; seed < SCENARIOS; seed++) {
      String difference = new Scenario(seed).play();
      if (difference != null) {
        wrong.add(difference);
      }
    }

    assertThat(wrong.stream().limit(REPORTED).collect(Collectors.joining("\n\n")))
        .as("%d of %d scenarios", wrong.size(), SCENARIOS)
        .isEmpty();
    assertThat(outcomes).containsOnlyKeys(RESTORED, "CHANGED_AFTERWARDS", "ACTIVE_LOADOUT_GONE");
  }

  /** One ship with its writes and undos. */
  private final class Scenario {

    private final int seed;
    private final Random random;
    private final ExchangeLoadoutUndoScene scene;
    private final ExchangeLoadoutUndoModel model = new ExchangeLoadoutUndoModel();
    private final Map<Loadout, UUID> ids = new HashMap<>();
    private final List<Instant> starts = new ArrayList<>();
    private final List<String> trace = new ArrayList<>();

    private Scenario(int seed) {
      this.seed = seed;
      random = new Random(seed);
      scene =
          new ExchangeLoadoutUndoScene(
              context,
              stage,
              HangarFixtures.of(context)
                  .withTag("Lr" + UUID.randomUUID())
                  .withCommitted(committed)
                  .member("loadout-random")
                  .getId());
    }

    /**
     * Plays the scenario.
     *
     * @return where it first differs from the model, or {@code null}
     */
    private @Nullable String play() throws Exception {
      memberWrites(1 + random.nextInt(4));
      int runs = 1 + random.nextInt(MAX_RUNS);
      for (int run = 0; run < runs; run++) {
        clientRuns();
        memberWrites(random.nextInt(3));
      }
      if (random.nextInt(3) == 0) {
        return undo(0);
      }
      for (int run = starts.size() - 1; run >= 0; run--) {
        String difference = undo(run);
        if (difference != null || random.nextInt(5) == 0) {
          return difference;
        }
        if (random.nextInt(4) == 0) {
          memberWrites(1);
        }
        if (random.nextInt(6) == 0) {
          clientRuns();
        }
      }
      return undo(0);
    }

    private void memberWrites(int count) throws Exception {
      for (int i = 0; i < count; i++) {
        write(Actor.MEMBER, starts.size() - 1);
      }
    }

    private void clientRuns() throws Exception {
      starts.add(scene.now());
      trace.add("run " + (starts.size() - 1) + ":");
      int writes = 1 + random.nextInt(MAX_RUN_WRITES);
      for (int i = 0; i < writes; i++) {
        write(Actor.CLIENT, starts.size() - 1);
        if (random.nextInt(5) == 0) {
          write(Actor.MEMBER, starts.size() - 1);
        }
      }
    }

    private void write(@NotNull Actor by, int run) throws Exception {
      List<Loadout> stored = model.stored();
      List<String> free =
          NAMES.stream()
              .filter(name -> stored.stream().noneMatch(loadout -> loadout.name().equals(name)))
              .toList();
      switch (stored.isEmpty() ? 0 : random.nextInt(6)) {
        case 0 -> create(by, run, free);
        case 1 -> rename(by, run, pick(stored), free);
        case 2 -> delete(by, run, pick(stored));
        default -> mark(by, run, stored);
      }
    }

    private void create(@NotNull Actor by, int run, @NotNull List<String> free) throws Exception {
      if (free.isEmpty()) {
        return;
      }
      String name = pick(free);
      trace.add(by + " creates " + name);
      ids.put(
          model.create(by, run, name),
          by == Actor.CLIENT ? scene.clientCreates(name) : scene.memberCreates(name));
    }

    private void rename(
        @NotNull Actor by, int run, @NotNull Loadout loadout, @NotNull List<String> free)
        throws Exception {
      if (free.isEmpty()) {
        return;
      }
      String name = pick(free);
      trace.add(by + " renames " + loadout.name() + " to " + name);
      if (by == Actor.CLIENT) {
        scene.clientRenames(ids.get(loadout), name);
      } else {
        scene.memberRenames(ids.get(loadout), name);
      }
      model.rename(by, run, loadout, name);
    }

    private void delete(@NotNull Actor by, int run, @NotNull Loadout loadout) throws Exception {
      trace.add(by + " deletes " + loadout.name());
      if (by == Actor.CLIENT) {
        scene.clientDeletes(ids.get(loadout));
      } else {
        scene.memberDeletes(ids.get(loadout));
      }
      model.delete(by, run, loadout);
    }

    private void mark(@NotNull Actor by, int run, @NotNull List<Loadout> stored) throws Exception {
      Loadout wanted = random.nextInt(4) == 0 ? null : pick(stored);
      if (wanted == model.active()) {
        return;
      }
      trace.add(by + " marks " + (wanted == null ? "none" : wanted.name()));
      UUID id = wanted == null ? null : ids.get(wanted);
      if (by == Actor.CLIENT) {
        scene.clientMarks(id);
      } else {
        scene.memberMarks(id);
      }
      model.mark(by, run, wanted);
    }

    private @Nullable String undo(int run) {
      trace.add("UNDO from run " + run);
      ExchangeUndoResultDto result = scene.undo(starts.get(run));
      Expected expected = model.undo(run);
      Map<String, UUID> stored = scene.loadouts();
      String wanted = describe(expected, names(model), nameOf(model.active()));
      String found =
          describe(
              new Expected(
                  result.restored(),
                  result.skipped().stream()
                      .map(ExchangeUndoResultDto.Skipped::reason)
                      .sorted()
                      .toList()),
              new TreeSet<>(stored.keySet()),
              activeName(stored));
      if (!wanted.equals(found)) {
        return "seed %d%n  %s%n  expected %s%n  found    %s"
            .formatted(seed, String.join("\n  ", trace), wanted, found);
      }
      model.stored().forEach(loadout -> ids.put(loadout, stored.get(loadout.name())));
      expected.reasons().forEach(reason -> outcomes.merge(reason, 1, Integer::sum));
      if (expected.restored() > 0) {
        outcomes.merge(RESTORED, 1, Integer::sum);
      }
      return null;
    }

    private @Nullable String activeName(@NotNull Map<String, UUID> stored) {
      UUID active = scene.active();
      return stored.entrySet().stream()
          .filter(entry -> entry.getValue().equals(active))
          .map(Map.Entry::getKey)
          .findFirst()
          .orElse(null);
    }

    private <T> @NotNull T pick(@NotNull List<T> from) {
      return from.get(random.nextInt(from.size()));
    }
  }

  private static @NotNull TreeSet<String> names(@NotNull ExchangeLoadoutUndoModel model) {
    return model.stored().stream()
        .map(Loadout::name)
        .collect(Collectors.toCollection(TreeSet::new));
  }

  private static @Nullable String nameOf(@Nullable Loadout loadout) {
    return loadout == null ? null : loadout.name();
  }

  private static @NotNull String describe(
      @NotNull Expected answer, @NotNull TreeSet<String> names, @Nullable String active) {
    return "%s, loadouts %s, active %s".formatted(answer, names, active);
  }
}
