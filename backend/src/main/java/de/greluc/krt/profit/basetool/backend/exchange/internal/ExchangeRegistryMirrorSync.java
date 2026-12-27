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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.kernel.ExternalServiceException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteSwitchChanged;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTool;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the registry's Redis mirror in line with the database (REQ-XCH-003): a change that takes
 * access away is mirrored before its commit and fails if the mirror cannot be written, every change
 * is mirrored again after it completes, and the reconcile repairs whatever is left.
 *
 * <p>Every read of the database state for the mirror holds the settings row lock, so a mirror write
 * never overtakes a registry change that is still open.
 */
@Slf4j
@Service
public class ExchangeRegistryMirrorSync {

  private final ExchangeRegistryMirror mirror;
  private final ExchangeClientRepository clientRepository;
  private final ExchangeSettingsRepository settingsRepository;
  private final EntityManager entityManager;
  private final MeterRegistry meterRegistry;
  private final ExchangeClientGauges clientGauges;
  private final TradeRouteTool tradeRouteTool;
  private final TransactionTemplate requiresNew;

  /**
   * Creates the sync.
   *
   * @param mirror the mirror, active or disabled
   * @param clientRepository the registry rows
   * @param settingsRepository the switch, its lock and the revision counter
   * @param meterRegistry the registry the write counter binds to
   * @param clientGauges the per-status client gauges every read of the registry refreshes
   * @param transactionManager the manager the resync's own transactions run in
   * @param entityManager reloads the settings row after an area switch's own write
   * @param tradeRouteTool tells whether the route tool is on
   */
  public ExchangeRegistryMirrorSync(
      @NotNull ExchangeRegistryMirror mirror,
      @NotNull ExchangeClientRepository clientRepository,
      @NotNull ExchangeSettingsRepository settingsRepository,
      @NotNull MeterRegistry meterRegistry,
      @NotNull ExchangeClientGauges clientGauges,
      @NotNull PlatformTransactionManager transactionManager,
      @NotNull EntityManager entityManager,
      @NotNull TradeRouteTool tradeRouteTool) {
    this.mirror = mirror;
    this.clientRepository = clientRepository;
    this.settingsRepository = settingsRepository;
    this.entityManager = entityManager;
    this.tradeRouteTool = tradeRouteTool;
    this.meterRegistry = meterRegistry;
    this.clientGauges = clientGauges;
    this.requiresNew = new TransactionTemplate(transactionManager);
    this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /**
   * Registers {@code basetool_exchange_mirror_writes_total} for every phase and outcome at zero, so
   * the first failure shows up as an increase.
   */
  @PostConstruct
  void registerWriteCounters() {
    for (ExchangeMirrorPhase phase : ExchangeMirrorPhase.values()) {
      for (String outcome :
          new String[] {
            ExchangeMetricNames.OUTCOME_WRITTEN,
            ExchangeMetricNames.OUTCOME_UNCHANGED,
            MetricNames.OUTCOME_FAILED
          }) {
        meterRegistry.counter(
            ExchangeMetricNames.EXCHANGE_MIRROR_WRITES,
            ExchangeMetricNames.TAG_PHASE,
            phase.getTag(),
            MetricNames.TAG_OUTCOME,
            outcome);
      }
    }
  }

  /**
   * Takes the settings row lock that serialises every registry change and every mirror write.
   *
   * @return the locked settings row
   * @throws IllegalStateException when the settings row is missing
   */
  @NotNull
  public ExchangeSettings lockSettings() {
    return settingsRepository
        .findByIdForUpdate(ExchangeSettings.SINGLETON_ID)
        .orElseThrow(() -> new IllegalStateException("exchange_settings row 1 is missing"));
  }

  /**
   * Reads the settings row without a lock.
   *
   * @return the settings row
   * @throws IllegalStateException when the settings row is missing
   */
  @NotNull
  public ExchangeSettings currentSettings() {
    return settingsRepository
        .findById(ExchangeSettings.SINGLETON_ID)
        .orElseThrow(() -> new IllegalStateException("exchange_settings row 1 is missing"));
  }

  /**
   * Writes one switch onto the locked settings row and returns the saved row. The global switch is
   * saved with the row, which bumps the row's version and {@code updatedAt}; every other switch is
   * written alone with its own counter and change time, which leaves the row's version and {@code
   * updatedAt} and every other switch's alone (REQ-BXCH-006, REQ-OXCH-009), and the row is
   * reloaded.
   *
   * @param target the switch
   * @param settings the locked settings row
   * @param enabled the switch's new state
   * @param at the change time of a switch other than the global one
   * @return the saved row, with the switch's version bumped
   */
  @NotNull
  ExchangeSettings saveSwitch(
      @NotNull ExchangeSwitch target,
      @NotNull ExchangeSettings settings,
      boolean enabled,
      @NotNull Instant at) {
    Optional<ExchangeSwitch.Area> area = target.area();
    if (area.isEmpty()) {
      settings.setEnabled(enabled);
      return settingsRepository.saveAndFlush(settings);
    }
    area.get().statement().apply(settingsRepository, settings.getId(), enabled, at);
    entityManager.refresh(settings);
    return settings;
  }

  /**
   * Reads the registry as the current transaction sees it, flushing pending changes first.
   *
   * @return the registry content
   */
  @NotNull
  public ExchangeRegistrySnapshot load() {
    clientRepository.flush();
    return ExchangeRegistrySnapshot.of(
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElse(null),
        tradeRouteTool.isEnabled(),
        clientRepository.findAllWithCapabilities());
  }

  /**
   * Mirrors a change from inside its transaction: when the change takes access away, the most
   * restrictive combination of before and after is written now, and a failure aborts the change; in
   * every case the mirror is brought in line again once the transaction has completed.
   *
   * @param before the registry at the start of the change
   * @param after the registry with the change applied
   * @throws ExternalServiceException when a restricting change could not be mirrored
   */
  public void mirrorChange(
      @NotNull ExchangeRegistrySnapshot before, @NotNull ExchangeRegistrySnapshot after) {
    if (mirror.isActive() && ExchangeRegistrySnapshot.restricts(before, after)) {
      try {
        mirror.write(
            ExchangeRegistrySnapshot.restrictiveMerge(before, after),
            settingsRepository.nextRevision());
        count(ExchangeMirrorPhase.PRE_COMMIT, ExchangeMetricNames.OUTCOME_WRITTEN);
      } catch (RuntimeException e) {
        count(ExchangeMirrorPhase.PRE_COMMIT, MetricNames.OUTCOME_FAILED);
        throw new ExternalServiceException("The exchange registry mirror could not be written", e);
      }
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            if (status == STATUS_COMMITTED) {
              clientGauges.update(after);
            }
            resyncQuietly(
                status == STATUS_COMMITTED
                    ? ExchangeMirrorPhase.POST_COMMIT
                    : ExchangeMirrorPhase.ROLLBACK);
          }
        });
  }

  /**
   * Mirrors a flip of the route tool's switch once it is committed (REQ-TXCH-001). A mirror that
   * cannot be written does not undo the flip: the backend's own gate reads the switch on every
   * request, and the reconcile repairs the mirror.
   *
   * @param change the switch's new state
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onTradeRouteSwitchChanged(@NotNull TradeRouteSwitchChanged change) {
    log.info("Mirroring the route tool's switch: enabled={}", change.enabled());
    resyncQuietly(ExchangeMirrorPhase.POST_COMMIT);
  }

  /**
   * Brings the mirror in line with the committed registry and swallows a failure, which stays
   * counted for the reconcile and the alert.
   *
   * @param phase why the resync runs
   */
  public void resyncQuietly(@NotNull ExchangeMirrorPhase phase) {
    try {
      resync(phase);
    } catch (RuntimeException e) {
      log.warn(
          "Exchange registry mirror resync ({}) failed; the reconcile will retry: {}",
          phase.getTag(),
          e.toString());
    }
  }

  /**
   * Brings the mirror in line with the committed registry, writing only when it differs.
   *
   * @param phase why the resync runs
   * @return {@code true} when the mirror was written
   * @throws RuntimeException when Redis could not be read or written
   */
  public boolean resync(@NotNull ExchangeMirrorPhase phase) {
    if (!mirror.isActive()) {
      return false;
    }
    try {
      Boolean written =
          requiresNew.execute(_ -> {
            lockSettings();
            ExchangeRegistrySnapshot truth = load();
            clientGauges.update(truth);
            Optional<ExchangeRegistrySnapshot> mirrored = mirror.read();
            if (mirrored.filter(value -> value.equals(truth)).isPresent()) {
              return false;
            }
            mirror.write(truth, settingsRepository.nextRevision());
            return true;
          });
      boolean wrote = Boolean.TRUE.equals(written);
      count(
          phase,
          wrote ? ExchangeMetricNames.OUTCOME_WRITTEN : ExchangeMetricNames.OUTCOME_UNCHANGED);
      return wrote;
    } catch (RuntimeException e) {
      count(phase, MetricNames.OUTCOME_FAILED);
      throw e;
    }
  }

  /**
   * Counts one mirror write attempt.
   *
   * @param phase when it ran
   * @param outcome {@code written}, {@code unchanged} or {@code failed}
   */
  private void count(@NotNull ExchangeMirrorPhase phase, @NotNull String outcome) {
    meterRegistry
        .counter(
            ExchangeMetricNames.EXCHANGE_MIRROR_WRITES,
            ExchangeMetricNames.TAG_PHASE,
            phase.getTag(),
            MetricNames.TAG_OUTCOME,
            outcome)
        .increment();
  }
}
