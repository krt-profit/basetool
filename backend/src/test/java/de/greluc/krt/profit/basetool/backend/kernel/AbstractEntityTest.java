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

package de.greluc.krt.profit.basetool.backend.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.proxy.LazyInitializer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Unit test for {@link AbstractEntity}: entities are equal by persistent class and id, and a
 * Hibernate proxy equals the entity it stands for without being initialised.
 */
class AbstractEntityTest {

  private static final UUID ID = UUID.fromString("6f1c2a52-58e4-4a63-9b0f-2d3c4e5f6a7b");

  @Test
  void entitiesOfOneClassWithTheSameIdAreEqual() {
    Thing first = new Thing(ID);
    Thing second = new Thing(ID);

    assertEquals(first, second);
    assertEquals(first.hashCode(), second.hashCode());
  }

  @Test
  void entitiesOfOneClassWithDifferentIdsAreNotEqual() {
    assertNotEquals(new Thing(ID), new Thing(UUID.randomUUID()));
  }

  @Test
  void anEntityWithoutAnIdEqualsOnlyItself() {
    Thing unsaved = new Thing(null);

    assertEquals(unsaved, unsaved);
    assertNotEquals(unsaved, new Thing(null));
  }

  @Test
  void entitiesOfDifferentClassesWithTheSameIdAreNotEqual() {
    assertNotEquals(new Thing(ID), new OtherThing(ID));
  }

  @Test
  void anEntityIsNotEqualToNullOrToAnotherType() {
    Thing thing = new Thing(ID);

    assertNotEquals(thing, null);
    assertNotEquals(thing, ID);
  }

  @Test
  void aProxyEqualsTheEntityItStandsForWithoutInitialisingIt() {
    LazyInitializer initializer = mock(LazyInitializer.class);
    doReturn(Thing.class).when(initializer).getPersistentClass();
    Thing entity = new Thing(ID);
    ThingProxy proxy = new ThingProxy(ID, initializer);

    assertEquals(entity, proxy);
    assertEquals(proxy, entity);
    assertEquals(entity.hashCode(), proxy.hashCode());
    verify(initializer, never()).initialize();
    verify(initializer, never()).getImplementation();
  }

  /** A concrete entity with a fixed id. */
  private static class Thing extends AbstractEntity<UUID> {

    private final @Nullable UUID id;

    Thing(@Nullable UUID id) {
      this.id = id;
    }

    @Override
    public @Nullable UUID getId() {
      return id;
    }
  }

  /** A second entity class, unrelated to {@link Thing}. */
  private static final class OtherThing extends AbstractEntity<UUID> {

    private final UUID id;

    OtherThing(UUID id) {
      this.id = id;
    }

    @Override
    public UUID getId() {
      return id;
    }
  }

  /** A Hibernate proxy of {@link Thing}, as Hibernate generates one: a subclass of the entity. */
  private static final class ThingProxy extends Thing implements HibernateProxy {

    private final transient LazyInitializer initializer;

    ThingProxy(UUID id, LazyInitializer initializer) {
      super(id);
      this.initializer = initializer;
    }

    @Override
    public Object writeReplace() {
      return this;
    }

    @Override
    public LazyInitializer getHibernateLazyInitializer() {
      return initializer;
    }
  }
}
