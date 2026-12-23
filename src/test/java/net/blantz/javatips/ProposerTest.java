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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProposerTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-19T10:00:00Z"), ZoneOffset.UTC);

  @TempDir Path dir;

  private static String entry(
      final String title, final String point, final String area, final int level, final String t) {
    return "{\"title\":\"%s\",\"point\":\"%s\",\"area\":\"%s\",\"level\":%d,\"template\":\"%s\"}"
        .formatted(title, point, area, level, t);
  }

  private static String good(final String title) {
    return entry(title, "What it teaches.", "java21", 2, "explainer");
  }

  private static String array(final String... entries) {
    return "Here you are:\n```json\n[" + String.join(",", entries) + "]\n```";
  }

  private Proposals proposals;
  private Topics topics;

  private Proposer proposer(final TipWriterTest.Chat chat) {
    proposals = new Proposals(dir);
    topics = new Topics("test-topics.json", proposals);
    return new Proposer(chat, "writer", topics, proposals, CLOCK);
  }

  @Test
  void usableTopicsBecomeProposalsWithAnIdAndTheDay() {
    final TipWriterTest.Chat chat =
        new TipWriterTest.Chat(array(good("Sequenced Collections: the new first and last")));
    final List<Proposals.Proposal> added = proposer(chat).propose();
    assertThat(added).hasSize(1);
    assertThat(added.getFirst().topic())
        .isEqualTo(
            new Topic(
                "sequenced-collections-the-new-first-and-last",
                "Sequenced Collections: the new first and last",
                "What it teaches.",
                "java21",
                2,
                "explainer"));
    assertThat(added.getFirst().state()).isEqualTo(Proposals.State.PROPOSED);
    assertThat(added.getFirst().proposedOn()).isEqualTo("2026-12-19");
    assertThat(proposals.pending()).isEqualTo(added);
    assertThat(chat.asked()).hasSize(1);
    assertThat(chat.asked().getFirst().model()).isEqualTo("writer");
    // The prompt names the topics that exist, so the model avoids them.
    assertThat(chat.asked().getFirst().userPrompt()).contains("A1", "A2");
  }

  @Test
  void whatIsKnownRejectedOrRepeatedIsLeftOut() {
    final TipWriterTest.Chat first = new TipWriterTest.Chat(array(good("Fresh One")));
    final Proposer proposer = proposer(first);
    proposer.propose();
    proposals.answer("fresh-one", Proposals.State.REJECTED);
    final TipWriterTest.Chat second =
        new TipWriterTest.Chat(
            array(
                good("a1"),
                good("Totally Different"),
                good("Fresh-One!"),
                good("Totally different"),
                good("Brand New")));
    final Proposer again = new Proposer(second, "writer", topics, proposals, CLOCK);
    assertThat(again.propose())
        .extracting(p -> p.topic().title())
        .containsExactly("Totally Different", "Brand New");
    assertThat(second.asked().getFirst().userPrompt()).contains("Fresh One");
  }

  @Test
  void aTopicThatBreaksALimitIsLeftOut() {
    final String ok = "What it teaches.";
    final String longTitle = "T".repeat(Proposer.MAX_TITLE + 1);
    final String maxTitle = "M".repeat(Proposer.MAX_TITLE);
    final String longPoint = "p".repeat(Proposer.MAX_POINT) + ".";
    final String maxPoint = "q".repeat(Proposer.MAX_POINT - 1) + ".";
    final TipWriterTest.Chat chat =
        new TipWriterTest.Chat(
            array(
                entry(longTitle, ok, "core", 1, "flow"),
                entry(maxTitle, ok, "core", 1, "flow"),
                entry("Long point", longPoint, "core", 1, "flow"),
                entry("Max point", maxPoint, "core", 1, "flow"),
                entry("No stop", "Without a full stop", "core", 1, "flow"),
                entry("Empty point", "", "core", 1, "flow"),
                entry("Bad area", ok, "kotlin", 1, "flow"),
                entry("Area java", ok, "java", 1, "flow"),
                entry("Level zero", ok, "core", 0, "flow"),
                entry("Level four", ok, "core", 4, "flow"),
                entry("Level three", ok, "spring", 3, "hierarchy"),
                entry("Bad template", ok, "core", 1, "poem"),
                entry("!!!", ok, "core", 1, "flow"),
                "{\"title\":\"Nothing else\"}"));
    assertThat(proposer(chat).propose())
        .extracting(p -> p.topic().title())
        .containsExactly(maxTitle, "Max point", "Level three");
  }

  @Test
  void everyTemplateIsAccepted() {
    final List<String> entries = new ArrayList<>();
    for (final String t :
        List.of("before-after", "explainer", "code-output", "flow", "hierarchy")) {
      entries.add(entry("Topic " + t, "Point.", "core", 1, t));
    }
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(array(entries.toArray(String[]::new)));
    assertThat(proposer(chat).propose()).hasSize(5);
  }

  @Test
  void nothingIsAskedWhileEightWaitForAnAnswer() {
    final TipWriterTest.Chat chat = new TipWriterTest.Chat();
    final Proposer proposer = proposer(chat);
    final List<Proposals.Proposal> waiting = new ArrayList<>();
    for (int i = 0; i < Proposer.MAX_PENDING - 1; i++) {
      waiting.add(
          new Proposals.Proposal(
              new Topic("w" + i, "W" + i, "p.", "core", 1, "flow"),
              Proposals.State.PROPOSED,
              "2026-12-18"));
    }
    proposals.add(waiting);
    chat.replies.add(array(good("Seventh Fits")));
    assertThat(proposer.propose()).hasSize(1);
    assertThatThrownBy(proposer::propose)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("8 proposed topics wait");
    assertThat(chat.asked()).hasSize(1);
  }

  @Test
  void anAnswerWithoutTopicsIsRefused() {
    assertThatThrownBy(() -> proposer(new TipWriterTest.Chat("no list here")).propose())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not a JSON array");
    assertThatThrownBy(() -> proposer(new TipWriterTest.Chat("[1, 2,]")).propose())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not a JSON array");
    assertThatThrownBy(() -> proposer(new TipWriterTest.Chat("] [")).propose())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not a JSON array");
    assertThatThrownBy(() -> proposer(new TipWriterTest.Chat("[]")).propose())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no usable topic");
    assertThat(proposals.all()).isEmpty();
  }

  @Test
  void anAcceptedTopicJoinsThePool() {
    final Proposer proposer = proposer(new TipWriterTest.Chat(array(good("Joiner"))));
    final int before = topics.all().size();
    proposer.propose();
    assertThat(topics.all()).hasSize(before);
    proposals.answer("joiner", Proposals.State.ACCEPTED);
    assertThat(topics.all()).hasSize(before + 1);
    assertThat(topics.all().getLast().id()).isEqualTo("joiner");
    assertThat(topics.find("joiner")).isPresent();
  }

  @Test
  void aSlugIsLowerCaseWordsAndAtMostTheTitleLength() {
    assertThat(Proposer.slug("  Hello, World -- 2!  ")).isEqualTo("hello-world-2");
    assertThat(Proposer.slug("???")).isEmpty();
  }

  @Test
  void aTopicWithTheIdOrTheTitleOfAnotherIsLeftOutWhicheverItMatches() {
    final Proposer proposer = proposer(new TipWriterTest.Chat());
    proposals.add(
        List.of(
            new Proposals.Proposal(
                new Topic("x", "Other", "p.", "core", 1, "flow"), Proposals.State.PROPOSED, "d"),
            new Proposals.Proposal(
                new Topic("ab", "A-B", "p.", "core", 1, "flow"), Proposals.State.PROPOSED, "d")));
    final TipWriterTest.Chat chat =
        new TipWriterTest.Chat(array(good("X"), good("A B"), good("Fine")));
    assertThat(new Proposer(chat, "writer", topics, proposals, CLOCK).propose())
        .extracting(p -> p.topic().title())
        .containsExactly("Fine");
    assertThat(proposer).isNotNull();
  }

  @Test
  void aTitleAlreadyAcceptedIsListedOnceInThePrompt() {
    final Proposer proposer = proposer(new TipWriterTest.Chat(array(good("Zebra Topic"))));
    proposer.propose();
    proposals.answer("zebra-topic", Proposals.State.ACCEPTED);
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(array(good("Another")));
    new Proposer(chat, "writer", topics, proposals, CLOCK).propose();
    final String prompt = chat.asked().getFirst().userPrompt();
    assertThat(prompt.split("Zebra Topic", -1)).hasSize(2);
  }
}
