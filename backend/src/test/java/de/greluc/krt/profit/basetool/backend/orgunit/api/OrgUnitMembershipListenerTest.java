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

package de.greluc.krt.profit.basetool.backend.orgunit.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.orgunit.api.events.OrgUnitMembershipChangedEvent;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.PreUpdate;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Unit tests for {@link OrgUnitMembershipListener} (REQ-ORG-033): a joined or left row publishes
 * the changed event for its account and unit, and only an insert or a delete calls the listener.
 */
@ExtendWith(MockitoExtension.class)
class OrgUnitMembershipListenerTest {

  @Mock private ApplicationEventPublisher eventPublisher;

  @Test
  void aJoinedOrLeftRow_publishesTheEventForItsAccountAndUnit() {
    UUID userId = UUID.randomUUID();
    UUID orgUnitId = UUID.randomUUID();
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(userId, orgUnitId));

    new OrgUnitMembershipListener(eventPublisher).joinedOrLeft(membership);

    verify(eventPublisher).publishEvent(new OrgUnitMembershipChangedEvent(userId, orgUnitId));
  }

  @Test
  void theListenerHooksTheInsertAndTheDelete_butNoUpdate() {
    Method[] callbacks = OrgUnitMembershipListener.class.getDeclaredMethods();

    assertThat(callbacks)
        .filteredOn(method -> method.isAnnotationPresent(PostPersist.class))
        .hasSize(1);
    assertThat(callbacks)
        .filteredOn(method -> method.isAnnotationPresent(PostRemove.class))
        .hasSize(1);
    assertThat(
            Arrays.stream(callbacks)
                .anyMatch(method ->
                    method.isAnnotationPresent(PostUpdate.class)
                        || method.isAnnotationPresent(PreUpdate.class)))
        .isFalse();
  }
}
