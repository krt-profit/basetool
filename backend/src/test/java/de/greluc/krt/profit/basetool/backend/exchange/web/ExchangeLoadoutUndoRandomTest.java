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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Actor;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Expected;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Loadout;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
 * Random writes of a member and two clients to one ship and its loadouts, then random undos of the
 * member and an administrator, each compared with {@link ExchangeLoadoutUndoModel}; and undos run
 * by run compared with one undo of all runs, without a model (REQ-LXCH-008). A seed always makes
 * the same writes. Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoRandomTest {

  private static final int SCENARIOS = 100;
  private static final int MAX_RUNS = 3;
  private static final int MAX_RUN_WRITES = 3;
  private static final int REPORTED = 5;
  private static final List<String> NAMES = List.of("Ada", "Bo", "Cy", "Di", "Ed");
  private static final String RESTORED = "restored";
  private static final List<Write> MEMBER_WRITES =
      List.of(Write.CREATE, Write.RENAME, Write.DELETE, Write.MARK, Write.MARK, Write.MARK);
  private static final List<Write> CLIENT_WRITES =
      List.of(
          Write.CREATE,
          Write.RENAME,
          Write.DELETE,
          Write.RETYPE,
          Write.MARK,
          Write.MARK,
          Write.MARK);

  @Autowired private WebApplicationContext context;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private ExchangeLoadoutStage stage;
  private ExchangeLoadoutStage otherStage;

  /** How often an undo ended with each reason, or restored something. */
  private final Map<String, Integer> outcomes = new TreeMap<>();

  @BeforeEach
  void setUp() {
    stage = new ExchangeLoadoutStage(context, committed);
    otherStage = new ExchangeLoadoutStage(context, committed);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    otherStage.close();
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

  @Test
  void undoneRunByRun_theMarkEndsAsAfterOneUndoOfAllRuns() throws Exception {
    List<String> wrong = new ArrayList<>();
    for (int seed = 0; seed < SCENARIOS; seed++) {
      Scenario runByRun = new Scenario(seed);
      Scenario atOnce = new Scenario(seed);
      runByRun.writesOfOneClient();
      atOnce.writesOfOneClient();
      Stream.of(runByRun.undoEveryRun(), atOnce.undoAtOnce())
          .flatMap(Optional::stream)
          .forEach(wrong::add);
      if (!Objects.equals(runByRun.activeLoadout(), atOnce.activeLoadout())) {
        wrong.add(
            "seed %d%n  %s%n  run by run %s%n  at once    %s"
                .formatted(
                    seed,
                    String.join("\n  ", runByRun.trace),
                    runByRun.activeLoadout(),
                    atOnce.activeLoadout()));
      }
    }

    assertThat(wrong.stream().limit(REPORTED).collect(Collectors.joining("\n\n")))
        .as("%d of %d scenarios", wrong.size(), SCENARIOS)
        .isEmpty();
  }

  /** What a write does. */
  private enum Write {
    CREATE,
    RENAME,
    DELETE,
    MARK,
    RETYPE
  }

  /** One ship with its writes and undos. */
  private final class Scenario {

    private final int seed;
    private final Random random;
    private final ExchangeLoadoutUndoScene scene;
    private final ExchangeLoadoutUndoModel model = new ExchangeLoadoutUndoModel(stage.type);

    /** The stored id of each loadout, in the order they were created. */
    private final Map<Loadout, UUID> ids = new LinkedHashMap<>();

    private final List<Instant> starts = new ArrayList<>();

    /** The client of each run. */
    private final List<Actor> clients = new ArrayList<>();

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
        return undo(clients.getFirst(), 0);
      }
      for (int run = starts.size() - 1; run >= 0; run--) {
        String difference = undo(clients.get(run), run);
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
      String difference = undo(Actor.CLIENT, 0);
      return difference == null ? undo(Actor.OTHER_CLIENT, 0) : difference;
    }

    /**
     * Lets the member and then one client write in a few runs. The client retypes the ship once at
     * most and deletes nothing, since a second undo knows neither a ship the first one retyped nor
     * a loadout it brought back.
     */
    private void writesOfOneClient() throws Exception {
      memberWrites(1 + random.nextInt(4));
      int runs = 2 + random.nextInt(MAX_RUNS);
      int retypedIn = random.nextInt(2 * runs);
      for (int run = 0; run < runs; run++) {
        startRun(Actor.CLIENT);
        if (run == retypedIn) {
          retype(Actor.CLIENT, run);
        }
        int writes = 1 + random.nextInt(MAX_RUN_WRITES);
        for (int i = 0; i < writes; i++) {
          write(Actor.CLIENT, run, List.of(Write.CREATE, Write.RENAME, Write.MARK, Write.MARK));
        }
      }
    }

    /**
     * Undoes the last run, then the one before, and so on.
     *
     * @return where it first differs from the model
     */
    private @NotNull Optional<String> undoEveryRun() {
      for (int run = starts.size() - 1; run >= 0; run--) {
        String difference = undo(Actor.CLIENT, run);
        if (difference != null) {
          return Optional.of(difference);
        }
      }
      return Optional.empty();
    }

    /**
     * Undoes all runs together.
     *
     * @return where it differs from the model
     */
    private @NotNull Optional<String> undoAtOnce() {
      return Optional.ofNullable(undo(Actor.CLIENT, 0));
    }

    private void memberWrites(int count) throws Exception {
      for (int i = 0; i < count; i++) {
        write(Actor.MEMBER, starts.size() - 1, MEMBER_WRITES);
      }
    }

    private void startRun(@NotNull Actor client) {
      starts.add(scene.now());
      clients.add(client);
      trace.add("run " + (starts.size() - 1) + ":");
    }

    private void clientRuns() throws Exception {
      Actor client = random.nextInt(3) == 0 ? Actor.OTHER_CLIENT : Actor.CLIENT;
      startRun(client);
      int writes = 1 + random.nextInt(MAX_RUN_WRITES);
      for (int i = 0; i < writes; i++) {
        write(client, starts.size() - 1, CLIENT_WRITES);
        if (random.nextInt(5) == 0) {
          write(Actor.MEMBER, starts.size() - 1, MEMBER_WRITES);
        }
      }
    }

    private void write(@NotNull Actor by, int run, @NotNull List<Write> choice) throws Exception {
      List<Loadout> stored = model.stored();
      List<String> free =
          NAMES.stream()
              .filter(name -> stored.stream().noneMatch(loadout -> loadout.name().equals(name)))
              .toList();
      switch (stored.isEmpty() ? Write.CREATE : pick(choice)) {
        case CREATE -> create(by, run, free);
        case RENAME -> rename(by, run, pick(stored), free);
        case DELETE -> delete(by, run, pick(stored));
        case MARK -> mark(by, run, stored);
        case RETYPE -> retype(by, run);
      }
    }

    private @NotNull ExchangeLoadoutStage stageOf(@NotNull Actor client) {
      return client == Actor.OTHER_CLIENT ? otherStage : stage;
    }

    private void retype(@NotNull Actor by, int run) throws Exception {
      UUID to = model.type().equals(stage.type) ? otherStage.type : stage.type;
      trace.add(by + " retypes the ship");
      scene.clientRetypes(stageOf(by), to);
      model.retype(by, run, to);
    }

    private void create(@NotNull Actor by, int run, @NotNull List<String> free) throws Exception {
      if (free.isEmpty()) {
        return;
      }
      String name = pick(free);
      trace.add(by + " creates " + name);
      ids.put(
          model.create(by, run, name),
          by == Actor.MEMBER ? scene.memberCreates(name) : scene.clientCreates(stageOf(by), name));
    }

    private void rename(
        @NotNull Actor by, int run, @NotNull Loadout loadout, @NotNull List<String> free)
        throws Exception {
      if (free.isEmpty()) {
        return;
      }
      String name = pick(free);
      trace.add(by + " renames " + loadout.name() + " to " + name);
      if (by == Actor.MEMBER) {
        scene.memberRenames(ids.get(loadout), name);
      } else {
        scene.clientRenames(stageOf(by), ids.get(loadout), name);
      }
      model.rename(by, run, loadout, name);
    }

    private void delete(@NotNull Actor by, int run, @NotNull Loadout loadout) throws Exception {
      trace.add(by + " deletes " + loadout.name());
      if (by == Actor.MEMBER) {
        scene.memberDeletes(ids.get(loadout));
      } else {
        scene.clientDeletes(stageOf(by), ids.get(loadout));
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
      if (by == Actor.MEMBER) {
        scene.memberMarks(id);
      } else {
        scene.clientMarks(stageOf(by), id);
      }
      model.mark(by, run, wanted);
    }

    private @Nullable String undo(@NotNull Actor client, int run) {
      boolean administrator = random.nextInt(3) == 0;
      trace.add((administrator ? "ADMINISTRATOR" : "UNDO") + " of " + client + " from run " + run);
      Expected result = undone(stageOf(client), starts.get(run), administrator);
      Expected expected = model.undo(client, run);
      Map<String, UUID> stored = scene.loadouts();
      String wanted = describe(expected, names(model), nameOf(model.active()));
      String found = describe(result, new TreeSet<>(stored.keySet()), activeName());
      List<String> misplaced = misplacedNames(stored);
      if (!wanted.equals(found) || !misplaced.isEmpty()) {
        return "seed %d%n  %s%n  expected %s%n  found    %s%n  names on another loadout %s"
            .formatted(seed, String.join("\n  ", trace), wanted, found, misplaced);
      }
      model.stored().forEach(loadout -> ids.put(loadout, stored.get(loadout.name())));
      expected.reasons().forEach(reason -> outcomes.merge(reason, 1, Integer::sum));
      if (expected.restored() > 0) {
        outcomes.merge(RESTORED, 1, Integer::sum);
      }
      return null;
    }

    /**
     * Lists the names that another loadout has than the one the model gives them to. A loadout the
     * undo brought back has a new id and is left out.
     *
     * @param stored the id of each stored loadout by its name
     * @return the names
     */
    private @NotNull List<String> misplacedNames(@NotNull Map<String, UUID> stored) {
      return model.stored().stream()
          .filter(ids::containsKey)
          .filter(loadout -> !ids.get(loadout).equals(stored.get(loadout.name())))
          .map(Loadout::name)
          .toList();
    }

    private @NotNull Expected undone(
        @NotNull ExchangeLoadoutStage client, @NotNull Instant since, boolean administrator) {
      if (administrator) {
        ExchangeUndoService.Outcome outcome = scene.undoAsAdministrator(client, since);
        return new Expected(
            outcome.restored(),
            outcome.skipped().stream().map(skipped -> skipped.reason().name()).sorted().toList());
      }
      ExchangeUndoResultDto result = scene.undo(client, since);
      return new Expected(
          result.restored(),
          result.skipped().stream().map(ExchangeUndoResultDto.Skipped::reason).sorted().toList());
    }

    private @Nullable String activeName() {
      UUID active = scene.active();
      return scene.loadouts().entrySet().stream()
          .filter(entry -> entry.getValue().equals(active))
          .map(Map.Entry::getKey)
          .findFirst()
          .orElse(null);
    }

    /**
     * Tells which loadout is active by its place among all that were created. Its name does not
     * tell it: undone run by run, a loadout can keep a name that one undo of all runs takes back.
     *
     * @return the place, or {@code null} when none is active
     */
    private @Nullable Integer activeLoadout() {
      UUID active = scene.active();
      if (active == null) {
        return null;
      }
      int place = List.copyOf(ids.values()).indexOf(active);
      assertThat(place).as("the active loadout is one of the created").isNotNegative();
      return place;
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
