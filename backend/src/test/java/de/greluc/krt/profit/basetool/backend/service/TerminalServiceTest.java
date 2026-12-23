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

package de.greluc.krt.profit.basetool.backend.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Unit tests for {@link TerminalService}'s override mutators: "set" writes the value and the {@code
 * *Overridden} flag, "clear" resets the flag and restores the value from the {@code uex*} mirror
 * columns.
 */
@ExtendWith(MockitoExtension.class)
class TerminalServiceTest {

  @Mock private TerminalRepository terminalRepository;

  @Mock private AuditRecorder auditRecorder;

  @Mock private ApplicationEventPublisher events;
  @InjectMocks private TerminalService service;

  @Test
  void everyAdminChangeIsAnnounced() {
    UUID id = UUID.randomUUID();
    when(terminalRepository.findById(id)).thenReturn(Optional.of(new Terminal()));

    service.updateTerminalVisibility(id, true);
    service.setLoadingDockOverride(id, true);
    service.clearLoadingDockOverride(id);
    service.setAutoLoadOverride(id, true);
    service.clearAutoLoadOverride(id);

    verify(events, times(5)).publishEvent(new TradeCatalogueChangedEvent());
  }

  @Test
  void setLoadingDockOverride_storesValueAndFlag() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.setLoadingDockOverride(id, true);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertTrue(cap.getValue().getHasLoadingDock());
    assertTrue(cap.getValue().getHasLoadingDockOverridden());
  }

  @Test
  void clearLoadingDockOverride_flipsFlagAndRevertsValueToUexMirror() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    terminal.setHasLoadingDock(true);
    terminal.setHasLoadingDockOverridden(true);
    terminal.setUexHasLoadingDock(false);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.clearLoadingDockOverride(id);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertFalse(
        cap.getValue().getHasLoadingDock(),
        "value column must revert to the UEX mirror so the materials filter and the UEX chip stop"
            + " seeing the stale admin-pinned value");
    assertFalse(cap.getValue().getHasLoadingDockOverridden());
  }

  @Test
  void clearLoadingDockOverride_revertsValueToNullWhenUexMirrorIsNull() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    terminal.setHasLoadingDock(true);
    terminal.setHasLoadingDockOverridden(true);
    terminal.setUexHasLoadingDock(null);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.clearLoadingDockOverride(id);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertNull(cap.getValue().getHasLoadingDock());
    assertFalse(cap.getValue().getHasLoadingDockOverridden());
  }

  @Test
  void setAutoLoadOverride_storesValueAndFlag() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.setAutoLoadOverride(id, false);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertFalse(cap.getValue().getIsAutoLoad());
    assertTrue(cap.getValue().getIsAutoLoadOverridden());
  }

  @Test
  void clearAutoLoadOverride_flipsFlagAndRevertsValueToUexMirror() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    terminal.setIsAutoLoad(true);
    terminal.setIsAutoLoadOverridden(true);
    terminal.setUexIsAutoLoad(false);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.clearAutoLoadOverride(id);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertFalse(
        cap.getValue().getIsAutoLoad(),
        "value column must revert to the UEX mirror so the materials filter and the UEX chip stop"
            + " seeing the stale admin-pinned value");
    assertFalse(cap.getValue().getIsAutoLoadOverridden());
  }

  @Test
  void clearAutoLoadOverride_revertsValueToNullWhenUexMirrorIsNull() {
    UUID id = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(id);
    terminal.setIsAutoLoad(true);
    terminal.setIsAutoLoadOverridden(true);
    terminal.setUexIsAutoLoad(null);
    when(terminalRepository.findById(id)).thenReturn(Optional.of(terminal));
    when(terminalRepository.save(any(Terminal.class))).thenAnswer(i -> i.getArgument(0));

    service.clearAutoLoadOverride(id);

    ArgumentCaptor<Terminal> cap = ArgumentCaptor.forClass(Terminal.class);
    verify(terminalRepository).save(cap.capture());
    assertNull(cap.getValue().getIsAutoLoad());
    assertFalse(cap.getValue().getIsAutoLoadOverridden());
  }
}
