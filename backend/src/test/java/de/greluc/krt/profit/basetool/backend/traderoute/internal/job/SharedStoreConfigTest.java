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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** Which keys the configured store writes (REQ-TRADE-039). */
class SharedStoreConfigTest {

  @SuppressWarnings("unchecked")
  private final ValueOperations<String, String> values = mock(ValueOperations.class);

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final ApplicationContextRunner application =
      new ApplicationContextRunner()
          .withPropertyValues("traderoute.jobs.redis-enabled=true")
          .withBean(StringRedisTemplate.class, () -> redis)
          .withUserConfiguration(SharedStoreConfig.class);

  @Test
  void aKeyNamesTheVersionAndItsBuildTime() {
    Properties build = new Properties();
    build.setProperty("version", "1.2.3");
    build.setProperty("time", "2954-06-15T12:00:00Z");

    assertThat(keyIn(application.withBean(BuildProperties.class, () -> new BuildProperties(build))))
        .isEqualTo("traderoute:1.2.3@2954-06-15T12:00:00Z:any");
  }

  @Test
  void aBuildWithoutAVersionHasAKeyOfItsOwn() {
    assertThat(keyIn(application)).isEqualTo("traderoute:dev:any");
  }

  private String keyIn(ApplicationContextRunner runner) {
    when(redis.opsForValue()).thenReturn(values);
    ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
    runner.run(context -> {
      context.getBean(SharedStore.class).write("any", "value", Duration.ofMinutes(1));
      verify(values).set(key.capture(), anyString(), any(Duration.class));
    });
    return key.getValue();
  }
}
