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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** The notice of lost loadouts follows the outcome of its own transaction (REQ-LOADOUT-055). */
class LostLoadoutNoticesTransactionTest {

  private final ApplicationEventPublisher publisher = mock();
  private final LostLoadoutNotices notices =
      new LostLoadoutNotices(mock(UserService.class), publisher);
  private final RecordingTransactionManager manager = new RecordingTransactionManager();
  private final TransactionTemplate outer = new TransactionTemplate(manager);
  private final TransactionTemplate own =
      new TransactionTemplate(
          manager,
          new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW));
  private final UUID member = UUID.randomUUID();

  @Test
  void aRollback_dropsTheNotedLosses_andTheNextCommitTellsOnlyItsOwn() {
    outer.executeWithoutResult(status -> {
      lose("Gladius", 2);
      status.setRollbackOnly();
    });
    verify(publisher, never()).publishEvent(any(Object.class));

    outer.executeWithoutResult(_ -> lose("Arrow", 1));

    assertThat(told()).containsExactly(Map.entry("Arrow", "1"));
  }

  @Test
  void aTransactionOfItsOwn_keepsItsLossesApart() {
    outer.executeWithoutResult(_ -> {
      lose("Gladius", 2);
      own.executeWithoutResult(status -> {
        lose("Arrow", 1);
        status.setRollbackOnly();
      });
      lose("Kraken", 3);
    });

    assertThat(told()).containsExactly(Map.entry("Gladius, Kraken", "5"));
  }

  private void lose(String shipType, long loadouts) {
    notices.lost(LoadoutLossNotice.ALWAYS, member, member, shipType, loadouts);
  }

  private List<Map.Entry<String, String>> told() {
    ArgumentCaptor<Object> published = ArgumentCaptor.captor();
    verify(publisher).publishEvent(published.capture());
    return published.getAllValues().stream()
        .map(NoticeEvent.class::cast)
        .map(notice -> Objects.requireNonNull(notice.renderParams()))
        .map(params -> Map.entry(params.get("ships"), params.get("loadouts")))
        .toList();
  }
}
