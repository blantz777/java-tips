/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package com.lantz.javatips;

import static org.assertj.core.api.Assertions.assertThat;

import com.lantz.appcommons.testing.DirectExecutorService;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DailyTest {

  @TempDir Path dir;

  @Test
  void theMorningRunLeavesASuggestionWaitingAndNoSecondOne() {
    final Topics topics = new Topics("test-topics.json");
    final TipStore store = new TipStore(dir);
    final TipService service =
        new TipService(
            store,
            new Suggester(topics, store),
            topics,
            new TipWriter(new TipWriterTest.Chat(), "writer", "checker", new CodeCheck()),
            new DirectExecutorService(),
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    final Daily daily = new Daily(service);
    daily.suggest();
    daily.suggest();
    assertThat(store.all()).hasSize(1).first().extracting(Tip::status).isEqualTo(Status.SUGGESTED);
    // With the pool used up the run only says so.
    store.all().forEach(t -> store.save(t.with(Status.POSTED)));
    topics
        .all()
        .forEach(
            t -> store.save(Tip.suggested("u-" + t.id(), t, "2026-12-01").with(Status.VETOED)));
    new Daily(service).suggest();
    assertThat(store.all()).hasSize(topics.all().size() + 1);
  }
}
