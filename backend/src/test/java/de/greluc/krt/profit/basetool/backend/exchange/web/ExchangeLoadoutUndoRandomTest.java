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

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeEntryLabels;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeResource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoSkipReason;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Actor;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Answer;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Expected;
import de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutUndoModel.Loadout;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
 * Random writes of a member and two clients to one ship, its loadouts and their shares, then random
 * undos of the member and an administrator, each compared with {@link ExchangeLoadoutUndoModel};
 * and undos run by run compared with one undo of all runs, without a model (REQ-LXCH-008). A seed
 * always makes the same writes. Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoRandomTest {

  private static final int SCENARIOS = 100;
  private static final int MAX_RUNS = 3;
  private static final int MAX_RUN_WRITES = 3;
  private static final int REPORTED = 5;
  private static final List<String> NAMES = List.of("Ada", "Bo", "Cy", "Di", "Ed");
  private static final int GUNS = 40;
  private static final String TYPE_NAME = "Exchange loadout ";

  /** One scenario in this many starts with the undo of a lost mark. */
  private static final int LOSES_THE_MARK_EVERY = 5;

  /** One write in this many is followed by the start or the end of a share. */
  private static final int SHARES_EVERY = 3;

  /** How often {@link #everyUndo_endsAsTheSpecificationSays} meets each case at least. */
  private static final Map<Case, Integer> AT_LEAST =
      Map.ofEntries(
          entry(Case.RESTORED, 58),
          entry(Case.CHANGED_AFTERWARDS, 49),
          entry(Case.ACTIVE_LOADOUT_GONE, 3),
          entry(Case.DELETED_ACTIVE_AGAIN, 6),
          entry(Case.DELETED_INACTIVE_NAMED, 9),
          entry(Case.TYPE_BACK, 16),
          entry(Case.MARK_BACK, 14),
          entry(Case.BOTH_CLIENTS, 25),
          entry(Case.OLDER_FIRST, 7),
          entry(Case.SEVERAL_OPS, 36),
          entry(Case.SHIPS_ONLY, 3),
          entry(Case.SHARE_ENDED, 11),
          entry(Case.SHARE_LEFT, 3),
          entry(Case.KEPT_FOR_SHARE, 6));

  /**
   * How often {@link #undoneRunByRun_theMarkEndsAsAfterOneUndoOfAllRuns} meets each case at least.
   */
  private static final Map<Case, Integer> RUN_BY_RUN_AT_LEAST =
      Map.of(Case.ENDS_ACTIVE, 18, Case.TYPE_BACK, 53, Case.MARK_BACK, 122, Case.SHARE_ENDED, 54);

  private static final List<Write> MEMBER_WRITES =
      List.of(Write.CREATE, Write.RENAME, Write.DELETE, Write.MARK, Write.MARK, Write.MARK);
  private static final List<Write> SET_WRITES =
      List.of(Write.RENAME, Write.DELETE, Write.MARK, Write.MARK);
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
  @Autowired private ExchangeEntryLabels labels;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private ExchangeLoadoutStage stage;
  private ExchangeLoadoutStage otherStage;

  /** One item for each loadout of a scenario. */
  private List<UUID> guns;

  private final Map<Case, Integer> cases = new EnumMap<>(Case.class);

  @BeforeEach
  void setUp() {
    stage = new ExchangeLoadoutStage(context, committed);
    otherStage = new ExchangeLoadoutStage(context, committed);
    guns = Stream.generate(() -> stage.item("WeaponGun", 2)).limit(GUNS).toList();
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
    assertMet(AT_LEAST);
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
      count(Case.ENDS_ACTIVE, atOnce.activeLoadout() != null);
    }

    assertThat(wrong.stream().limit(REPORTED).collect(Collectors.joining("\n\n")))
        .as("%d of %d scenarios", wrong.size(), SCENARIOS)
        .isEmpty();
    assertMet(RUN_BY_RUN_AT_LEAST);
  }

  private void assertMet(@NotNull Map<Case, Integer> atLeast) {
    assertThat(atLeast)
        .allSatisfy((wanted, times) ->
            assertThat(cases.getOrDefault(wanted, 0))
                .as("%s in %s", wanted, cases)
                .isGreaterThanOrEqualTo(times));
  }

  private void count(@NotNull Case met, boolean happened) {
    if (happened) {
      cases.merge(met, 1, Integer::sum);
    }
  }

  /** What the scenarios are to contain. */
  private enum Case {
    /** An undo sets something back. */
    RESTORED,

    /** An undo leaves something alone. */
    CHANGED_AFTERWARDS,

    /** An undo clears the mark. */
    ACTIVE_LOADOUT_GONE,

    /** A deleted loadout returns active. */
    DELETED_ACTIVE_AGAIN,

    /** A deleted loadout returns inactive, and the answer names it. */
    DELETED_INACTIVE_NAMED,

    /** The ship has its earlier type again. */
    TYPE_BACK,

    /** A mark a client set is back where it was. */
    MARK_BACK,

    /** One undo of all runs ends with an active loadout. */
    ENDS_ACTIVE,

    /** Both clients write in one scenario. */
    BOTH_CLIENTS,

    /** The runs of both clients are undone from the oldest on. */
    OLDER_FIRST,

    /** A change set has several ops. */
    SEVERAL_OPS,

    /** An administrator takes back the client's writes to ships alone. */
    SHIPS_ONLY,

    /** An undo ends a share the client started. */
    SHARE_ENDED,

    /** An undo ends one share and leaves another. */
    SHARE_LEFT,

    /** A loadout the client created stays because somebody else shares it. */
    KEPT_FOR_SHARE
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

    /** Decides about shares alone, so that they leave the other writes of a seed as they are. */
    private final Random sharing;

    private final ExchangeLoadoutUndoScene scene;
    private final ExchangeLoadoutUndoModel model = new ExchangeLoadoutUndoModel(stage.type);

    /** The stored id of each loadout, in the order they were created. */
    private final Map<Loadout, UUID> ids = new LinkedHashMap<>();

    private final List<Instant> starts = new ArrayList<>();

    /** The client of each run. */
    private final List<Actor> clients = new ArrayList<>();

    private final List<String> trace = new ArrayList<>();

    /** The change set that takes the client's writes, or {@code null} when each has its own. */
    private ExchangeLoadoutChangeSet set;

    private int created;

    private Scenario(int seed) {
      this.seed = seed;
      random = new Random(seed);
      sharing = new Random(~seed);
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
      if (seed % LOSES_THE_MARK_EVERY == 0) {
        String difference = undoOfALostMark();
        if (difference != null) {
          return difference;
        }
      }
      memberWrites(1 + random.nextInt(4));
      int runs = 1 + random.nextInt(MAX_RUNS);
      for (int run = 0; run < runs; run++) {
        clientRuns();
        memberWrites(random.nextInt(3));
      }
      boolean bothClients = clients.stream().distinct().count() > 1;
      count(Case.BOTH_CLIENTS, bothClients);
      if (random.nextInt(3) == 0) {
        return undo(clients.getFirst(), 0);
      }
      boolean olderFirst = random.nextBoolean();
      count(Case.OLDER_FIRST, olderFirst && bothClients);
      for (int run : order(olderFirst)) {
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
     * Undoes a client's delete of the active loadout after the member or the other client marked
     * another one, which can be one the client created and deletes as well.
     *
     * @return where it differs from the model, or {@code null}
     */
    private @Nullable String undoOfALostMark() throws Exception {
      create(Actor.MEMBER, starts.size());
      create(Actor.MEMBER, starts.size());
      Loadout lost = model.stored().getFirst();
      mark(Actor.MEMBER, starts.size(), lost);
      Actor client = anyClient();
      startRun(client);
      delete(client, 0, lost);
      switch (random.nextInt(3)) {
        case 0 -> mark(Actor.MEMBER, 0, model.stored().getFirst());
        case 1 -> {
          create(client, 0);
          Loadout own = model.stored().getLast();
          mark(Actor.MEMBER, 0, own);
          delete(client, 0, own);
        }
        default -> {
          Actor otherClient = client == Actor.CLIENT ? Actor.OTHER_CLIENT : Actor.CLIENT;
          startRun(otherClient);
          mark(otherClient, 1, model.stored().getFirst());
        }
      }
      return undo(client, 0);
    }

    private @NotNull Actor anyClient() {
      return random.nextBoolean() ? Actor.OTHER_CLIENT : Actor.CLIENT;
    }

    /**
     * Tells in which order the runs are undone.
     *
     * @param olderFirst whether from the oldest on
     * @return the runs
     */
    private @NotNull List<Integer> order(boolean olderFirst) {
      List<Integer> runs = IntStream.range(0, starts.size()).boxed().toList();
      return olderFirst ? runs : runs.reversed();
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
        String difference = undo(Actor.CLIENT, run, random.nextInt(3) == 0, false);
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
      return Optional.ofNullable(undo(Actor.CLIENT, 0, random.nextInt(3) == 0, false));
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
      Actor client = anyClient();
      startRun(client);
      int writes = 1 + random.nextInt(MAX_RUN_WRITES);
      for (int i = 0; i < writes; i++) {
        if (random.nextInt(3) == 0) {
          writeSeveral(client, starts.size() - 1);
        } else {
          write(client, starts.size() - 1, CLIENT_WRITES);
        }
        if (random.nextInt(5) == 0) {
          write(Actor.MEMBER, starts.size() - 1, MEMBER_WRITES);
        }
      }
    }

    /**
     * Lets a client write several times in one change set. A loadout it creates can only be the
     * last one, since the ops after it could not name it.
     */
    private void writeSeveral(@NotNull Actor client, int run) throws Exception {
      int before = trace.size();
      set = scene.changes(stageOf(client));
      final ExchangeLoadoutChangeSet several = set;
      int ops = 2 + random.nextInt(2);
      for (int i = 1; i < ops && !model.stored().isEmpty(); i++) {
        write(client, run, SET_WRITES);
      }
      final Loadout last = random.nextInt(2) == 0 ? null : created(client, run);
      set = null;
      if (trace.size() == before) {
        return;
      }
      trace.add("in one change set: " + (trace.size() - before));
      count(Case.SEVERAL_OPS, trace.size() - before > 2);
      several.send();
      if (last != null) {
        ids.put(last, scene.named(last.name()));
      }
      shareOrEnd(client, run);
    }

    private void write(@NotNull Actor by, int run, @NotNull List<Write> choice) throws Exception {
      List<Loadout> stored = model.stored();
      switch (stored.isEmpty() ? Write.CREATE : pick(choice)) {
        case CREATE -> create(by, run);
        case RENAME -> rename(by, run, pick(stored));
        case DELETE -> delete(by, run, pick(deletable()));
        case MARK -> mark(by, run, random.nextInt(4) == 0 ? null : pick(stored));
        case RETYPE -> retype(by, run);
      }
      if (set == null) {
        shareOrEnd(by, run);
      }
    }

    /** Shares one of the loadouts now and then, or ends its share when one runs. */
    private void shareOrEnd(@NotNull Actor by, int run) throws Exception {
      List<Loadout> stored = model.stored();
      if (stored.isEmpty() || sharing.nextInt(SHARES_EVERY) != 0) {
        return;
      }
      Loadout loadout = stored.get(sharing.nextInt(stored.size()));
      UUID id = ids.get(loadout);
      if (loadout.isShared()) {
        trace.add(by + " ends the share of " + loadout.name());
        if (by == Actor.MEMBER) {
          scene.memberEndsShare(id);
        } else {
          scene.clientEndsShare(stageOf(by), id);
        }
        model.endShare(loadout);
        return;
      }
      trace.add(by + " shares " + loadout.name());
      if (by == Actor.MEMBER) {
        scene.memberShares(id);
      } else {
        scene.clientShares(stageOf(by), id);
      }
      model.share(by, run, loadout);
    }

    /** Lists the loadouts, the active one and the one active before it more often. */
    private @NotNull List<Loadout> deletable() {
      List<Loadout> stored = model.stored();
      List<Loadout> marked =
          Stream.of(model.active(), model.formerlyActive())
              .filter(Objects::nonNull)
              .filter(stored::contains)
              .toList();
      return Stream.of(stored, marked, marked).flatMap(List::stream).toList();
    }

    private @NotNull ExchangeLoadoutStage stageOf(@NotNull Actor client) {
      return client == Actor.OTHER_CLIENT ? otherStage : stage;
    }

    /** Applies one op of a client, or adds it to the change set that is open. */
    private void send(@NotNull Actor by, @NotNull Consumer<ExchangeLoadoutChangeSet> op)
        throws Exception {
      if (set != null) {
        op.accept(set);
        return;
      }
      ExchangeLoadoutChangeSet single = scene.changes(stageOf(by));
      op.accept(single);
      single.send();
    }

    private void retype(@NotNull Actor by, int run) throws Exception {
      UUID to = model.type().equals(stage.type) ? otherStage.type : stage.type;
      trace.add(by + " retypes the ship");
      scene.clientRetypes(stageOf(by), to);
      model.retype(by, run, to);
    }

    private void create(@NotNull Actor by, int run) throws Exception {
      Loadout loadout = created(by, run);
      if (loadout != null) {
        ids.put(loadout, scene.named(loadout.name()));
      }
    }

    /**
     * Creates a loadout with an item of its own under a free name.
     *
     * @param by who
     * @param run the client's run
     * @return the loadout, or {@code null} when every name is taken
     */
    private @Nullable Loadout created(@NotNull Actor by, int run) throws Exception {
      List<String> free = freeNames();
      if (free.isEmpty()) {
        return null;
      }
      String name = pick(free);
      UUID gun = guns.get(created++);
      trace.add(by + " creates " + name);
      if (by == Actor.MEMBER) {
        scene.memberCreates(name, gun);
      } else {
        send(by, changes -> changes.create(name, gun));
      }
      return model.create(by, run, name, gun);
    }

    private @NotNull List<String> freeNames() {
      List<Loadout> stored = model.stored();
      return NAMES.stream()
          .filter(name -> stored.stream().noneMatch(loadout -> loadout.name().equals(name)))
          .toList();
    }

    private void rename(@NotNull Actor by, int run, @NotNull Loadout loadout) throws Exception {
      List<String> free = freeNames();
      if (free.isEmpty()) {
        return;
      }
      String name = pick(free);
      trace.add(by + " renames " + loadout.name() + " to " + name);
      if (by == Actor.MEMBER) {
        scene.memberRenames(ids.get(loadout), name);
      } else {
        send(by, changes -> changes.rename(ids.get(loadout), name));
      }
      model.rename(by, run, loadout, name);
    }

    private void delete(@NotNull Actor by, int run, @NotNull Loadout loadout) throws Exception {
      trace.add(by + " deletes " + loadout.name());
      if (by == Actor.MEMBER) {
        scene.memberDeletes(ids.get(loadout));
      } else {
        send(by, changes -> changes.delete(ids.get(loadout)));
      }
      model.delete(by, run, loadout);
    }

    private void mark(@NotNull Actor by, int run, @Nullable Loadout wanted) throws Exception {
      if (wanted == model.active()) {
        return;
      }
      trace.add(by + " marks " + (wanted == null ? "none" : wanted.name()));
      UUID id = wanted == null ? null : ids.get(wanted);
      if (by == Actor.MEMBER) {
        scene.memberMarks(id);
      } else {
        send(by, changes -> changes.mark(id));
      }
      model.mark(by, run, wanted);
    }

    private @Nullable String undo(@NotNull Actor client, int run) {
      boolean administrator = random.nextInt(3) == 0;
      return undo(client, run, administrator, administrator && random.nextBoolean());
    }

    private @Nullable String undo(
        @NotNull Actor client, int run, boolean administrator, boolean shipsOnly) {
      trace.add(
          "%s of %s from run %d%s"
              .formatted(
                  administrator ? "ADMINISTRATOR" : "UNDO",
                  client,
                  run,
                  shipsOnly ? ", ships only" : ""));
      Answer answer =
          administrator
              ? undoneByAdministrator(stageOf(client), starts.get(run), shipsOnly)
              : undoneByMember(stageOf(client), starts.get(run));
      Expected expected = model.undo(client, run, shipsOnly);
      Map<String, UUID> stored = scene.loadouts();
      String wanted =
          describe(expected.answer(), guns(model), nameOf(model.active()), sharedNames(model));
      String found =
          describe(answer, new TreeMap<>(scene.guns()), activeName(), scene.sharedNames());
      List<String> misplaced = misplacedNames(stored);
      if (!wanted.equals(found) || !misplaced.isEmpty()) {
        return "seed %d%n  %s%n  expected %s%n  found    %s%n  names on another loadout %s"
            .formatted(seed, String.join("\n  ", trace), wanted, found, misplaced);
      }
      model.stored().forEach(loadout -> ids.put(loadout, stored.get(loadout.name())));
      countCases(expected, shipsOnly);
      return null;
    }

    private void countCases(@NotNull Expected expected, boolean shipsOnly) {
      List<String> skipped = expected.answer().skipped();
      count(Case.RESTORED, expected.answer().restored() > 0);
      count(
          Case.CHANGED_AFTERWARDS,
          skipped.stream().anyMatch(entry -> entry.endsWith(ExchangeLoadoutUndoModel.CHANGED)));
      count(
          Case.ACTIVE_LOADOUT_GONE,
          skipped.stream().anyMatch(entry -> entry.endsWith(ExchangeLoadoutUndoModel.ACTIVE_GONE)));
      count(Case.DELETED_ACTIVE_AGAIN, expected.activeReturned());
      count(Case.DELETED_INACTIVE_NAMED, !expected.answer().inactive().isEmpty());
      count(Case.TYPE_BACK, expected.typeReturned());
      count(Case.MARK_BACK, expected.markReturned());
      count(Case.SHIPS_ONLY, shipsOnly && expected.answer().restored() > 0);
      boolean sharesEnded = expected.answer().endedShares() > 0;
      count(Case.SHARE_ENDED, sharesEnded);
      count(Case.SHARE_LEFT, sharesEnded && !sharedNames(model).isEmpty());
      count(Case.KEPT_FOR_SHARE, expected.keptForShare());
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

    private @NotNull Answer undoneByMember(
        @NotNull ExchangeLoadoutStage client, @NotNull Instant since) {
      ExchangeUndoResultDto result = scene.undo(client, since);
      return new Answer(
          result.restored(),
          result.skipped().stream()
              .map(skipped -> skipped(skipped.resource(), skipped.label(), skipped.reason()))
              .sorted()
              .toList(),
          result.inactiveLoadouts(),
          result.endedShares());
    }

    private @NotNull Answer undoneByAdministrator(
        @NotNull ExchangeLoadoutStage client, @NotNull Instant since, boolean shipsOnly) {
      ExchangeUndoService.Outcome outcome =
          scene.undoAsAdministrator(client, since, shipsOnly ? ExchangeResource.SHIP : null);
      long cleared =
          outcome.skipped().stream()
              .filter(skipped -> skipped.reason() == ExchangeUndoSkipReason.ACTIVE_LOADOUT_GONE)
              .count();
      assertThat(outcome.changed()).as("changed entries").isEqualTo(outcome.restored() + cleared);
      Map<UUID, String> names = labels.label(outcome.skippedEntries());
      return new Answer(
          outcome.restored(),
          outcome.skipped().stream()
              .map(skipped ->
                  skipped(
                      skipped.resource().name(),
                      names.get(skipped.journalEntryId()),
                      skipped.reason().name()))
              .sorted()
              .toList(),
          labels.restoredLoadouts(outcome.inactive()).values().stream().sorted().toList(),
          outcome.endedShares());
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

  private static @NotNull String skipped(
      @NotNull String resource, @Nullable String label, @NotNull String reason) {
    return ExchangeLoadoutUndoModel.skipped(
        resource, String.valueOf(label).replace(TYPE_NAME, ""), reason);
  }

  private static @NotNull TreeMap<String, UUID> guns(@NotNull ExchangeLoadoutUndoModel model) {
    return model.stored().stream()
        .collect(Collectors.toMap(Loadout::name, Loadout::gun, (one, _) -> one, TreeMap::new));
  }

  private static @NotNull List<String> sharedNames(@NotNull ExchangeLoadoutUndoModel model) {
    return model.stored().stream().filter(Loadout::isShared).map(Loadout::name).sorted().toList();
  }

  private static @Nullable String nameOf(@Nullable Loadout loadout) {
    return loadout == null ? null : loadout.name();
  }

  private static @NotNull String describe(
      @NotNull Answer answer,
      @NotNull TreeMap<String, UUID> guns,
      @Nullable String active,
      @NotNull List<String> shared) {
    return "%s, loadouts %s, active %s, shared %s".formatted(answer, guns, active, shared);
  }
}
