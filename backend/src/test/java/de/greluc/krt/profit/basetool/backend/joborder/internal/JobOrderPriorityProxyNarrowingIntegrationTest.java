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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedProfitSquadron;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderHandover;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItemHandover;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Verifies against PostgreSQL that a priority change never narrows an {@code OrgUnit} proxy to a
 * Staffel when it loads the handovers of the moved order after locking the queue (REQ-DATA-013).
 */
@SpringBootTest
class JobOrderPriorityProxyNarrowingIntegrationTest extends MaterialContributionTestSupport {

  /** The Hibernate logger that reports a proxy narrowing. */
  private static final String PERSISTENCE_CONTEXT_LOGGER = "org.hibernate.orm.persistenceContext";

  /** Collects the persistence-context warnings this test's thread emits. */
  private ThreadWarnings warnings;

  /** Attaches a warning collector for the test thread to the persistence-context logger. */
  @BeforeEach
  void captureNarrowing() {
    Logger logger = persistenceContextLogger();
    warnings = new ThreadWarnings(Thread.currentThread().getName());
    warnings.setContext(logger.getLoggerContext());
    warnings.start();
    logger.addAppender(warnings);
  }

  /** Detaches the warning collector again. */
  @AfterEach
  void releaseNarrowing() {
    persistenceContextLogger().detachAppender(warnings);
    warnings.stop();
  }

  /**
   * Moves an order whose handover was executed by a Staffel the reorder lock first loads as another
   * order's unit, and expects no narrowing warning.
   *
   * @param kind the order kind, which decides the handover association that names the Staffel
   * @throws Exception when the public HTTP operation fails
   */
  @ParameterizedTest
  @EnumSource(
      value = JobOrderType.class,
      names = {"MATERIAL", "ITEM"})
  void aPriorityChangeNarrowsNoOrgUnitProxy(@NotNull JobOrderType kind) throws Exception {
    Queue queue = seedQueue(kind);
    warnings.clear();

    mvc()
        .perform(
            put("/api/v1/orders/{id}/priority", queue.movedOrderId())
                .param("priority", String.valueOf(queue.targetPriority()))
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());

    assertThat(warnings.messages()).isEmpty();
  }

  /**
   * The two committed orders of a fixture queue.
   *
   * @param movedOrderId the order whose handover names the executing Staffel
   * @param targetPriority the slot of the other order, the moved order's destination
   */
  private record Queue(UUID movedOrderId, int targetPriority) {}

  /**
   * Commits two adjacent orders: the first belongs to the executing Staffel, the second to another
   * Staffel and carries one handover the executing Staffel recorded.
   *
   * @param kind the kind of the moved order
   * @return the moved order and its destination slot
   */
  private @NotNull Queue seedQueue(@NotNull JobOrderType kind) {
    return transactionTemplate.execute(_ -> {
      String tag = UUID.randomUUID().toString().substring(0, 8);
      Squadron responsible =
          persistedProfitSquadron(
              squadronRepository, orgUnitRepository, "Prio-R-" + tag, "PR" + tag);
      committed.orgUnit(responsible.getId());
      Squadron executing =
          persistedProfitSquadron(
              squadronRepository, orgUnitRepository, "Prio-E-" + tag, "PE" + tag);
      committed.orgUnit(executing.getId());

      int last = jobOrderRepository.findMaxPriority().orElse(0);
      jobOrderRepository.save(
          JobOrder.builder()
              .responsibleOrgUnit(executing)
              .requestingOrgUnit(executing)
              .handle("prio-other-" + tag)
              .priority(last + 1)
              .build());
      JobOrder moved =
          JobOrder.builder()
              .type(kind)
              .responsibleOrgUnit(responsible)
              .requestingOrgUnit(responsible)
              .handle("prio-moved-" + tag)
              .priority(last + 2)
              .build();
      Instant handedOver = Instant.now();
      if (kind == JobOrderType.ITEM) {
        moved.addItemHandover(
            JobOrderItemHandover.builder()
                .handoverTime(handedOver)
                .recipientHandle("prio-recipient")
                .executingSquadron(executing)
                .build());
      } else {
        moved.addHandover(
            JobOrderHandover.builder()
                .handoverTime(handedOver)
                .recipientHandle("prio-recipient")
                .executingSquadron(executing)
                .build());
      }
      return new Queue(jobOrderRepository.save(moved).getId(), last + 1);
    });
  }

  private static @NotNull Logger persistenceContextLogger() {
    return (Logger) LoggerFactory.getLogger(PERSISTENCE_CONTEXT_LOGGER);
  }

  /** Keeps the warnings and their project call sites that one thread logs. */
  @RequiredArgsConstructor
  private static final class ThreadWarnings extends AppenderBase<ILoggingEvent> {

    /** The thread whose events are kept; the shared context logs from other threads too. */
    private final String threadName;

    /** Each kept warning with the project frames that led to it. */
    private final List<String> kept = new CopyOnWriteArrayList<>();

    @Override
    protected void append(ILoggingEvent event) {
      if (event.getLevel().isGreaterOrEqual(Level.WARN)
          && threadName.equals(event.getThreadName())) {
        kept.add(event.getFormattedMessage() + " at " + projectFrames());
      }
    }

    /**
     * Names the innermost project frames of the logging call, which runs on this stack.
     *
     * @return up to four project frames, innermost first
     */
    private static @NotNull String projectFrames() {
      return StackWalker.getInstance()
          .walk(frames ->
              frames
                  .filter(frame -> frame.getClassName().startsWith("de.greluc."))
                  .filter(frame -> !frame.getClassName().startsWith(ThreadWarnings.class.getName()))
                  .limit(4)
                  .map(frame -> frame.getClassName() + "." + frame.getMethodName())
                  .collect(Collectors.joining(" <- ")));
    }

    /** Forgets the warnings the fixture's own transaction logged. */
    void clear() {
      kept.clear();
    }

    /**
     * Returns the kept warnings.
     *
     * @return each warning with its project call sites, in logging order
     */
    @NotNull
    List<String> messages() {
      return List.copyOf(kept);
    }
  }
}
