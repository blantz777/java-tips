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

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The day's round: suggest a tip, accept or veto it, write and draw it, accept or veto the poster,
 * and note that it was posted. A veto brings another suggestion at once.
 */
@Service
public class TipService {

  private static final Logger LOG = LoggerFactory.getLogger(TipService.class);

  private final TipStore store;
  private final Suggester suggester;
  private final Topics topics;
  private final TipWriter writer;
  private final ExecutorService workers;
  private final Clock clock;
  private final Supplier<String> ids;

  @Autowired
  public TipService(
      final TipStore store,
      final Suggester suggester,
      final Topics topics,
      final TipWriter writer,
      final ExecutorService workers,
      final Clock clock) {
    this(store, suggester, topics, writer, workers, clock, () -> UUID.randomUUID().toString());
  }

  TipService(
      final TipStore store,
      final Suggester suggester,
      final Topics topics,
      final TipWriter writer,
      final ExecutorService workers,
      final Clock clock,
      final Supplier<String> ids) {
    this.store = store;
    this.suggester = suggester;
    this.topics = topics;
    this.writer = writer;
    this.workers = workers;
    this.clock = clock;
    this.ids = ids;
  }

  /**
   * Today's tip: the one in hand (even a posted one), or a new suggestion when there is none.
   *
   * @return the tip, or empty when the pool is used up
   */
  public Optional<Tip> today() {
    synchronized (this) {
      final String day = LocalDate.now(clock).toString();
      final Optional<Tip> open =
          store.all().reversed().stream()
              .filter(t -> t.day().equals(day) && live(t.status()))
              .findFirst();
      return open.isPresent() ? open : suggest(day);
    }
  }

  /** The latest tips, newest first. */
  public List<Tip> recent(final int limit) {
    final List<Tip> all = store.all();
    return all.reversed().stream().limit(limit).toList();
  }

  /** The tip with this id. */
  public Tip get(final String id) {
    return store.find(id).orElseThrow(() -> new NoSuchElementException("no tip " + id));
  }

  /** Accepts a suggestion: the model writes it and it is drawn. */
  public Tip accept(final String id) {
    synchronized (this) {
      return start(expect(id, Status.SUGGESTED));
    }
  }

  /** Tries a failed tip again. */
  public Tip retry(final String id) {
    synchronized (this) {
      return start(expect(id, Status.FAILED));
    }
  }

  /** Vetoes a suggestion, with a reason if the user gave one; brings the next suggestion. */
  public Optional<Tip> veto(final String id, final String reason) {
    synchronized (this) {
      final Tip tip = expect(id, Status.SUGGESTED);
      store.save(tip.withReason(Status.VETOED, reason));
      return suggest(tip.day());
    }
  }

  /**
   * Vetoes a finished poster, or gives up a tip whose writing failed for another.
   *
   * @param redraw true to draw the same tip another way (a finished poster only), false to drop it
   *     and bring another
   * @return the tip now in hand
   */
  public Optional<Tip> vetoPoster(final String id, final String reason, final boolean redraw) {
    synchronized (this) {
      final boolean failed = !redraw && get(id).status() == Status.FAILED;
      final Tip tip = failed ? get(id) : expect(id, Status.DRAWN);
      if (redraw) return Optional.of(start(tip.withPosterVeto(reason)));
      store.save(tip.withReason(Status.DROPPED, reason));
      return suggest(tip.day());
    }
  }

  /** Notes that the user posted a finished poster. */
  public Tip posted(final String id) {
    synchronized (this) {
      return store.save(expect(id, Status.DRAWN).with(Status.POSTED));
    }
  }

  private Optional<Tip> suggest(final String day) {
    final Optional<Topic> next = suggester.next(LocalDate.parse(day));
    return next.map(topic -> store.save(Tip.suggested(ids.get(), topic, day)));
  }

  private Tip expect(final String id, final Status wanted) {
    final Tip tip = get(id);
    if (tip.status() != wanted) {
      throw new IllegalStateException("tip " + id + " is " + tip.status() + ", not " + wanted);
    }
    return tip;
  }

  private Tip start(final Tip tip) {
    final Tip writing = store.save(tip.withContent(Status.WRITING, null, null));
    workers.execute(() -> finish(writing));
    return writing;
  }

  private void finish(final Tip writing) {
    final Topic topic = topics.find(writing.topicId()).orElseThrow();
    final TipWriter.Written written = writer.write(topic, writing.posterVetoes());
    final Tip done =
        written.content() == null
            ? writing.withContent(Status.FAILED, null, written.problem())
            : writing.withContent(Status.DRAWN, written.content(), written.problem());
    store.save(done);
    LOG.info("{}: {}", topic.id(), done.status());
  }

  /** Whether a tip still stands: one that was vetoed or dropped is out of the day. */
  private static boolean live(final Status status) {
    return status != Status.VETOED && status != Status.DROPPED;
  }
}
