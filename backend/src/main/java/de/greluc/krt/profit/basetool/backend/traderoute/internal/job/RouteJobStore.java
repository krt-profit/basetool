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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobOutcome;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the route jobs where every replica finds them (REQ-TRADE-039). A job is readable for thirty
 * minutes after its end.
 */
@Component
@RequiredArgsConstructor
class RouteJobStore {

  /** How long a job is readable after its end. */
  static final Duration READABLE = Duration.ofMinutes(30);

  /** How long a computation counts as alive without a sign of its worker. */
  static final Duration LEASE = Duration.ofSeconds(15);

  /** Longer than any computation waits, runs and is read; only a lost one lives so long. */
  static final Duration UNFINISHED = Duration.ofHours(2);

  private static final String JOB = "job:";
  private static final String RUN = "run:";
  private static final String HOLDERS = "holders:";
  private static final String LEASED = "lease:";
  private static final String ENDED_BY = "end:";
  private static final String DECIDED = "decided:";
  private static final String WRITING = "writing:";
  private static final String FINGERPRINT = "fingerprint:";
  private static final String SEARCH = "search:";
  private static final String KEPT = "kept:";

  private final SharedStore store;
  private final JsonMapper json;
  private final Clock clock;
  private final JobTally tally;

  /**
   * Stores a job.
   *
   * @param ticket the job
   * @param run its computation
   */
  void save(@NotNull JobTicket ticket, @NotNull RouteRun run) {
    store.write(JOB + ticket.id(), CompactJson.write(json, ticket), lifetimeOf(run));
  }

  /**
   * Stores a computation. An ended one lives for the readable time from now on.
   *
   * @param run the computation
   */
  void save(@NotNull RouteRun run) {
    store.write(RUN + run.id(), CompactJson.write(json, run), lifetimeOf(run));
  }

  /**
   * Gives a computation's sign of life and stores it, unless the last sign is too old: then it
   * counts as aborted, and its end may be stored already.
   *
   * @param run the computation
   * @return whether it is stored
   */
  boolean saveAlive(@NotNull RouteRun run) {
    boolean alive = renewLease(run.id());
    if (alive) {
      save(run);
    }
    return alive;
  }

  /**
   * Gives a computation's sign of life and stores its end, unless it counts as aborted already.
   * However many replicas end a computation, one end takes effect.
   *
   * @param run the ended computation
   * @param writer who ends it; the same one may repeat the call
   * @return whether this end took effect
   */
  boolean saveEnd(@NotNull RouteRun run, @NotNull UUID writer) {
    if (!renewLease(run.id()) || !takesEffect(run.id(), writer)) {
      return false;
    }
    save(run);
    return true;
  }

  /** Decides between replicas that end a computation at the same time. */
  private boolean takesEffect(@NotNull UUID runId, @NotNull UUID writer) {
    String key = ENDED_BY + runId;
    return store.claim(key, writer.toString(), LEASE)
        || store.read(key).filter(writer.toString()::equals).isPresent();
  }

  /**
   * Lets a computation count as aborted unless it ended.
   *
   * @param runId the computation
   */
  void dropLease(@NotNull UUID runId) {
    store.remove(LEASED + runId);
  }

  /**
   * Finds a job of a member and channel.
   *
   * @param jobId the job
   * @param owner who asks
   * @return the job, or nothing when it is unknown, expired or another's
   */
  @NotNull
  Optional<JobTicket> find(@NotNull UUID jobId, @NotNull JobOwner owner) {
    return ticket(jobId).filter(ticket -> ticket.owner().equals(owner));
  }

  /**
   * Finds a computation. One whose worker gave no sign for too long has ended as aborted.
   *
   * @param runId the computation
   * @return the computation, or nothing when it is unknown or expired
   */
  @NotNull
  Optional<RouteRun> find(@NotNull UUID runId) {
    Optional<RouteRun> found = read(runId);
    if (found.isEmpty() || found.get().status().isEnded() || isLeased(runId)) {
      return found;
    }
    return read(runId)
        .map(run -> {
          if (run.status().isEnded()) {
            return run;
          }
          RouteRun aborted = run.aborted(clock.instant());
          if (takesEffect(runId, UUID.randomUUID())) {
            save(aborted);
            tally.ended(() -> ticketsOf(runId), RouteJobOutcome.LEASE_EXPIRED);
          }
          return aborted;
        });
  }

  @NotNull
  private Optional<JobTicket> ticket(@NotNull UUID jobId) {
    return store.read(JOB + jobId).flatMap(text -> CompactJson.read(json, text, JobTicket.class));
  }

  /**
   * Lists the jobs that get their end from a computation. One that left it meanwhile gets its end
   * from its own.
   *
   * @param runId the computation
   * @return the jobs
   */
  @NotNull
  @Unmodifiable
  List<JobTicket> ticketsOf(@NotNull UUID runId) {
    return holders(runId).stream()
        .flatMap(holder -> ticket(holder.jobId()).stream())
        .filter(ticket -> currentRunOf(ticket).equals(runId))
        .toList();
  }

  @NotNull
  private Optional<RouteRun> read(@NotNull UUID runId) {
    return store.read(RUN + runId).flatMap(text -> CompactJson.read(json, text, RouteRun.class));
  }

  /**
   * Lets a computation that ended be read for the readable time from now on.
   *
   * @param runId the computation
   * @return whether it is still there
   */
  boolean keepReadable(@NotNull UUID runId) {
    return store.prolong(RUN + runId, READABLE);
  }

  /**
   * Forgets a computation nobody waits for.
   *
   * @param runId the computation
   */
  void forget(@NotNull UUID runId) {
    store.remove(RUN + runId);
    store.remove(LEASED + runId);
    store.remove(HOLDERS + runId);
    store.remove(WRITING + runId);
  }

  /**
   * Forgets a job, which then takes no place among those its member keeps.
   *
   * @param ticket the job
   */
  void forget(@NotNull JobTicket ticket) {
    store.remove(JOB + ticket.id());
    store.take(KEPT + ticket.owner().memberId(), KeptJob.of(ticket).text());
  }

  /**
   * Decides once which computation gives a job its end: the one it waits for or the one split off
   * for it. The first call decides for every replica. It binds nobody longer than that computation
   * is alive, since a dead one gives the end aborted.
   *
   * @param jobId the job
   * @param runId the computation that wants to give the end
   * @return the computation that gives it
   */
  @NotNull
  UUID decide(@NotNull UUID jobId, @NotNull UUID runId) {
    String key = DECIDED + jobId;
    return store.claim(key, runId.toString(), UNFINISHED)
        ? runId
        : store.read(key).map(UUID::fromString).orElse(runId);
  }

  /**
   * Finds the computation a job shows.
   *
   * @param ticket the job
   * @return the one that gives its end once that is decided, else the one it was started with
   */
  @NotNull
  UUID currentRunOf(@NotNull JobTicket ticket) {
    return store.read(DECIDED + ticket.id()).map(UUID::fromString).orElse(ticket.runId());
  }

  /**
   * Notes that a computation is about to write its result, so that no job leaves it any more, not
   * even one that joins now.
   *
   * @param runId the computation
   */
  void beginWriting(@NotNull UUID runId) {
    store.write(WRITING + runId, "", UNFINISHED);
  }

  /**
   * Whether a computation writes its result or has written it.
   *
   * @param runId the computation
   * @return {@code true} from the moment its result counts for every job that waits
   */
  boolean isWriting(@NotNull UUID runId) {
    return store.read(WRITING + runId).isPresent();
  }

  /**
   * Marks a computation as alive.
   *
   * @param runId the computation
   */
  void lease(@NotNull UUID runId) {
    store.write(LEASED + runId, "", LEASE);
  }

  /**
   * Gives a sign of life.
   *
   * @param runId the computation
   * @return {@code false} when the last sign is too old and the computation counts as aborted
   */
  boolean renewLease(@NotNull UUID runId) {
    return store.prolong(LEASED + runId, LEASE);
  }

  private boolean isLeased(@NotNull UUID runId) {
    return store.read(LEASED + runId).isPresent();
  }

  /**
   * Lets the jobs of a computation that is over live for the readable time.
   *
   * @param runId the computation
   */
  void settle(@NotNull UUID runId) {
    holders(runId).forEach(holder -> store.prolong(JOB + holder.jobId(), READABLE));
    store.prolong(HOLDERS + runId, READABLE);
    dropLease(runId);
  }

  /**
   * Lets a job hold a computation, to wait for it or to read what it found.
   *
   * @param run the computation
   * @param holder the job
   */
  void hold(@NotNull RouteRun run, @NotNull JobHolder holder) {
    store.add(HOLDERS + run.id(), holder.text(), lifetimeOf(run));
  }

  /**
   * Takes a job off a computation.
   *
   * @param runId the computation
   * @param holder the job
   */
  void release(@NotNull UUID runId, @NotNull JobHolder holder) {
    store.take(HOLDERS + runId, holder.text());
  }

  /**
   * Lists the jobs that hold a computation.
   *
   * @param runId the computation
   * @return the jobs
   */
  @NotNull
  @Unmodifiable
  List<JobHolder> holders(@NotNull UUID runId) {
    return store.members(HOLDERS + runId).stream().map(JobHolder::parse).toList();
  }

  /**
   * Finds the computation of a request.
   *
   * @param fingerprint the request's fingerprint
   * @return the computation, or nothing when no lately asked request equals it
   */
  @NotNull
  Optional<UUID> runOf(@NotNull String fingerprint) {
    return store.read(FINGERPRINT + fingerprint).map(UUID::fromString);
  }

  /**
   * Names the computation of a request unless one is named.
   *
   * @param fingerprint the request's fingerprint
   * @param runId the computation
   * @return whether none was named
   */
  boolean claim(@NotNull String fingerprint, @NotNull UUID runId) {
    return store.claim(FINGERPRINT + fingerprint, runId.toString(), UNFINISHED);
  }

  /**
   * Names the computation of a request, whichever was named before.
   *
   * @param fingerprint the request's fingerprint
   * @param runId the computation
   */
  void replace(@NotNull String fingerprint, @NotNull UUID runId) {
    store.write(FINGERPRINT + fingerprint, runId.toString(), UNFINISHED);
  }

  /**
   * Stops offering a computation to equal requests.
   *
   * @param fingerprint the request's fingerprint
   * @param runId the computation
   */
  void withdraw(@NotNull String fingerprint, @NotNull UUID runId) {
    if (runOf(fingerprint).filter(runId::equals).isPresent()) {
      store.remove(FINGERPRINT + fingerprint);
    }
  }

  /**
   * Finds the one search of a member and channel.
   *
   * @param owner the member and the channel
   * @return the job that was the last to become it, expired or not
   */
  @NotNull
  Optional<UUID> searchOf(@NotNull JobOwner owner) {
    return store.read(searchKey(owner)).map(UUID::fromString);
  }

  /**
   * Makes a job the one search of its member and channel (REQ-TRADE-042).
   *
   * @param ticket the job
   * @return the search it replaces, or nothing when there was none
   */
  @NotNull
  Optional<UUID> replaceSearch(@NotNull JobTicket ticket) {
    return store
        .swap(searchKey(ticket.owner()), ticket.id().toString(), UNFINISHED)
        .map(UUID::fromString);
  }

  @NotNull
  private static String searchKey(@NotNull JobOwner owner) {
    String channel = owner.channel().isExchange() ? owner.channel().clientId() : "";
    return SEARCH + owner.memberId() + ":" + channel;
  }

  /**
   * Counts a job among those its member keeps and forgets the oldest beyond the limit.
   *
   * @param ticket the new job
   * @param most how many jobs a member keeps
   * @return the forgotten jobs that were still there
   */
  @NotNull
  List<JobTicket> keep(@NotNull JobTicket ticket, int most) {
    UUID member = ticket.owner().memberId();
    String key = KEPT + member;
    store.add(key, KeptJob.of(ticket).text(), UNFINISHED);
    List<KeptJob> kept = store.members(key).stream().map(KeptJob::parse).sorted().toList();
    List<JobTicket> forgotten = new ArrayList<>();
    for (KeptJob old : kept.subList(0, Math.max(0, kept.size() - most))) {
      store.take(key, old.text());
      ticket(old.jobId()).ifPresent(forgotten::add);
      store.remove(JOB + old.jobId());
    }
    return forgotten;
  }

  @NotNull
  private static Duration lifetimeOf(@NotNull RouteRun run) {
    return run.status().isEnded() ? READABLE : UNFINISHED;
  }
}
