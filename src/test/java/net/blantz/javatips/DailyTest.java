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
package net.blantz.javatips;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

class DailyTest {

  @TempDir Path dir;

  @Test
  void theMorningRunLeavesASuggestionWaitingAndNoSecondOne() {
    final Proposals proposals = new Proposals(dir);
    final Topics topics = new Topics("test-topics.json", proposals);
    final TipStore store = new TipStore(dir);
    final Proposer proposer =
        new Proposer(
            new TipWriterTest.Chat(
                "[{\"title\":\"Weekly\",\"point\":\"p.\",\"area\":\"core\",\"level\":1,"
                    + "\"template\":\"flow\"}]",
                new net.blantz.cloudchat.CloudChatException("ollama error: down", null),
                "[]"),
            "writer",
            topics,
            proposals,
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    final TipService service =
        new TipService(
            store,
            new Suggester(topics, store),
            topics,
            new TipWriter(new TipWriterTest.Chat(), "writer", "checker", new CodeCheck()),
            new DirectExecutorService(),
            Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC));
    final Daily daily = new Daily(service, proposer);
    daily.propose();
    assertThat(proposals.pending()).hasSize(1);
    daily.propose();
    daily.propose();
    assertThat(proposals.pending()).hasSize(1);
    final Logger log = (Logger) LoggerFactory.getLogger(Daily.class);
    final ListAppender<ILoggingEvent> logged = new ListAppender<>();
    logged.start();
    log.addAppender(logged);
    log.setLevel(Level.INFO);
    daily.suggest();
    daily.suggest();
    log.detachAppender(logged);
    assertThat(logged.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .containsOnly("today's tip: " + store.all().getFirst().title() + " (SUGGESTED)");
    assertThat(store.all()).hasSize(1).first().extracting(Tip::status).isEqualTo(Status.SUGGESTED);
    // With the pool used up the run only says so.
    store.all().forEach(t -> store.save(t.with(Status.POSTED)));
    topics
        .all()
        .forEach(
            t -> store.save(Tip.suggested("u-" + t.id(), t, "2026-12-01").with(Status.VETOED)));
    new Daily(service, proposer).suggest();
    assertThat(store.all()).hasSize(topics.all().size() + 1);
  }
}
