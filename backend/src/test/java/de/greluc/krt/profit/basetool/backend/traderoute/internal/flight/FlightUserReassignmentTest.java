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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The flights of two accounts that become one (REQ-SEC-046, REQ-TRADE-135). */
@SpringBootTest
class FlightUserReassignmentTest {

  @Autowired private ApplicationContext context;
  @Autowired private FlightUserReassignment reassignment;
  @Autowired private FlightChanges changes;
  @Autowired private FlightHistory history;
  @Autowired private PlatformTransactionManager transactions;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld emptied;
  private MemberFlight flight;

  @BeforeEach
  void setUp() {
    emptied = new FlightWorld(context, committed);
    flight = emptied.flying(emptied.market.a, emptied.market.c);
  }

  @Test
  void aFlightFollowsItsMember() {
    UUID surviving = emptied.hangar.member("surviving").getId();

    merge(surviving);

    assertThat(changes.show(surviving).id()).isEqualTo(flight.id());
    assertThat(history.list(surviving)).isEmpty();
  }

  @Test
  void theSurvivingAccountKeepsItsOwnFlight_andTheOtherOneEnds() {
    FlightWorld surviving = new FlightWorld(context, committed);
    MemberFlight kept = surviving.flying(surviving.market.a, surviving.market.b);

    merge(surviving.member());

    assertThat(changes.show(surviving.member()).id()).isEqualTo(kept.id());
    assertThat(history.list(surviving.member()))
        .singleElement()
        .returns(FlightOutcome.ABANDONED, FlightHistoryLine::outcome)
        .returns(flight.route().title(), FlightHistoryLine::title);
    assertThat(history.list(emptied.member())).isEmpty();
  }

  private void merge(UUID surviving) {
    new TransactionTemplate(transactions)
        .executeWithoutResult(_ -> reassignment.reassign(emptied.member(), surviving));
  }
}
