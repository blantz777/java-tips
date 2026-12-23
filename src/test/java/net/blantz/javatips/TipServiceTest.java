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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TipServiceTest {

  @TempDir Path dir;

  private TipWriterTest.Chat chat;
  private TipService service;
  private Clock clock;

  @BeforeEach
  void setUp() {
    clock = Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC);
    service = build(clock);
  }

  private TipService build(final Clock at) {
    return build(at, "id");
  }

  private TipService build(final Clock at, final String prefix) {
    final Topics topics = new Topics("test-topics.json");
    final TipStore store = new TipStore(dir);
    chat = new TipWriterTest.Chat();
    final AtomicInteger next = new AtomicInteger();
    return new TipService(
        store,
        new Suggester(topics, store),
        topics,
        new TipWriter(chat, "writer", "checker", new CodeCheck()),
        new DirectExecutorService(),
        at,
        () -> prefix + next.incrementAndGet());
  }

  /** The replies of a poster that passes its checks. */
  private void goodPoster() {
    chat.replies.add(Samples.GOOD_JSON);
    chat.replies.add("OK");
  }

  @Test
  void todayIsASuggestionAndStaysTheSameUntilTheUserActs() {
    final Tip tip = service.today().orElseThrow();
    assertThat(tip.status()).isEqualTo(Status.SUGGESTED);
    assertThat(tip.day()).isEqualTo("2026-12-18");
    assertThat(service.today()).contains(tip);
    assertThat(service.get(tip.id())).isEqualTo(tip);
  }

  @Test
  void anAcceptedTipIsWrittenAndDrawn() {
    goodPoster();
    final Tip tip = service.today().orElseThrow();
    final Tip writing = service.accept(tip.id());
    assertThat(writing.status()).isEqualTo(Status.WRITING);
    final Tip done = service.get(tip.id());
    assertThat(done.status()).isEqualTo(Status.DRAWN);
    assertThat(done.content()).isNotNull();
    assertThat(service.today()).contains(done);
  }

  @Test
  void aVetoBringsAnotherSuggestionAtOnceAndTheVetoedOneNeverReturns() {
    final Tip first = service.today().orElseThrow();
    final Tip second = service.veto(first.id(), " too basic ").orElseThrow();
    assertThat(second.id()).isNotEqualTo(first.id());
    assertThat(second.topicId()).isNotEqualTo(first.topicId());
    assertThat(service.get(first.id()).status()).isEqualTo(Status.VETOED);
    assertThat(service.get(first.id()).reason()).isEqualTo(" too basic ");
    assertThat(service.today()).contains(second);
  }

  @Test
  void whenThePoolIsUsedUpThereIsNoTip() {
    Tip tip = service.today().orElseThrow();
    for (int i = 0; i < 5; i++) tip = service.veto(tip.id(), "").orElseThrow();
    assertThat(service.veto(tip.id(), "")).isEmpty();
    assertThat(service.today()).isEmpty();
  }

  @Test
  void aFailedWriteCanBeTriedAgain() {
    chat.replies.add(new net.blantz.cloudchat.CloudChatException("down", null));
    final Tip tip = service.today().orElseThrow();
    service.accept(tip.id());
    final Tip failed = service.get(tip.id());
    assertThat(failed.status()).isEqualTo(Status.FAILED);
    assertThat(failed.problem()).contains("down");
    assertThat(failed.content()).isNull();
    goodPoster();
    service.retry(tip.id());
    assertThat(service.get(tip.id()).status()).isEqualTo(Status.DRAWN);
  }

  @Test
  void aFailedWriteCanBeGivenUpForAnotherTipButNotDrawnAgain() {
    chat.replies.add(new net.blantz.cloudchat.CloudChatException("down", null));
    final Tip tip = service.today().orElseThrow();
    service.accept(tip.id());
    assertThat(service.get(tip.id()).status()).isEqualTo(Status.FAILED);
    assertThatThrownBy(() -> service.vetoPoster(tip.id(), "", true))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is FAILED, not DRAWN");
    final Tip other = service.vetoPoster(tip.id(), "", false).orElseThrow();
    assertThat(other.id()).isNotEqualTo(tip.id());
    assertThat(other.status()).isEqualTo(Status.SUGGESTED);
    assertThat(service.get(tip.id()).status()).isEqualTo(Status.DROPPED);
    assertThat(service.today()).contains(other);
    // A suggestion is neither: it is vetoed, not dropped.
    assertThatThrownBy(() -> service.vetoPoster(other.id(), "", false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is SUGGESTED, not DRAWN");
  }

  @Test
  void aPosterVetoAsksForTheSameTipDrawnAgainWithTheReasonTold() {
    goodPoster();
    final Tip tip = service.today().orElseThrow();
    service.accept(tip.id());
    goodPoster();
    final Tip again = service.vetoPoster(tip.id(), "dull picture", true).orElseThrow();
    assertThat(again.id()).isEqualTo(tip.id());
    assertThat(service.get(tip.id()).status()).isEqualTo(Status.DRAWN);
    assertThat(service.get(tip.id()).posterVetoes()).containsExactly("dull picture");
    assertThat(chat.asked()).anyMatch(r -> r.userPrompt().contains("saying: dull picture."));
  }

  @Test
  void aPosterVetoCanDropTheTipForAnother() {
    goodPoster();
    final Tip tip = service.today().orElseThrow();
    service.accept(tip.id());
    final Tip other = service.vetoPoster(tip.id(), "wrong emphasis", false).orElseThrow();
    assertThat(other.id()).isNotEqualTo(tip.id());
    assertThat(service.get(tip.id()).status()).isEqualTo(Status.DROPPED);
    assertThat(service.get(tip.id()).reason()).isEqualTo("wrong emphasis");
    assertThat(service.today()).contains(other);
  }

  @Test
  void aPostedTipStaysTheDaysTip() {
    goodPoster();
    final Tip tip = service.today().orElseThrow();
    service.accept(tip.id());
    assertThat(service.posted(tip.id()).status()).isEqualTo(Status.POSTED);
    assertThat(service.today()).map(Tip::id).contains(tip.id());
  }

  @Test
  void anotherDayBringsAnotherSuggestion() {
    final Tip today = service.today().orElseThrow();
    final TipService tomorrow = build(Clock.offset(clock, java.time.Duration.ofDays(1)), "next");
    assertThat(tomorrow.today().orElseThrow().id()).isNotEqualTo(today.id());
    assertThat(tomorrow.recent(10)).extracting(Tip::id).startsWith("next1").hasSize(2);
  }

  @Test
  void anActionAtTheWrongTimeOrOnAnUnknownTipIsRefused() {
    final Tip tip = service.today().orElseThrow();
    assertThatThrownBy(() -> service.posted(tip.id()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is SUGGESTED, not DRAWN");
    assertThatThrownBy(() -> service.retry(tip.id())).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> service.accept("nope")).isInstanceOf(NoSuchElementException.class);
    assertThat(service.recent(0)).isEmpty();
  }

  @Test
  void aDroppedTipIsNotTheDaysTipEvenWhenNoOtherIsLeft() {
    Tip tip = service.today().orElseThrow();
    for (int i = 0; i < 4; i++) tip = service.veto(tip.id(), "").orElseThrow();
    goodPoster();
    service.accept(tip.id());
    tip = service.vetoPoster(tip.id(), "dull", false).orElseThrow();
    assertThat(service.veto(tip.id(), "")).isEmpty();
    assertThat(service.today()).isEmpty();
  }
}
