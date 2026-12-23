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

import java.io.UncheckedIOException;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class TopicsTest {

  @Test
  void thePoolThatComesWithTheAppIsWellFormed() {
    final Topics topics = new Topics();
    assertThat(topics.all()).hasSizeGreaterThan(30);
    assertThat(topics.all()).extracting(Topic::id).doesNotHaveDuplicates();
    assertThat(topics.all())
        .allSatisfy(
            t -> {
              assertThat(t.level()).isBetween(1, 3);
              assertThat(t.template())
                  .isIn("before-after", "explainer", "code-output", "flow", "hierarchy");
              assertThat(t.title()).isNotBlank();
              assertThat(t.point()).endsWith(".");
            });
    assertThat(new HashSet<>(topics.all().stream().map(Topic::level).toList()))
        .containsExactlyInAnyOrder(1, 2, 3);
  }

  @Test
  void aTopicMayCarryANoteAndOneWithoutHasAnEmptyOne() throws Exception {
    final Topics topics = new Topics();
    assertThat(topics.find("foreign-function-api"))
        .hasValueSatisfying(
            t -> assertThat(t.note()).contains("Linker.nativeLinker()", "There is no CLinker"));
    assertThat(topics.find("module-basics")).map(Topic::note).contains("");
    assertThat(new Topic("a", "A", "P.", "core", 1, "explainer").note()).isEmpty();
    assertThat(new Topic("a", "A", "P.", "core", 1, "explainer", null).note()).isEmpty();
    assertThat(new Topic("a", "A", "P.", "core", 1, "explainer", "N").note()).isEqualTo("N");
    final var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    final Topic kept =
        mapper.readValue(
            mapper.writeValueAsString(new Topic("a", "A", "P.", "core", 1, "explainer", "N")),
            Topic.class);
    assertThat(kept.note()).isEqualTo("N");
  }

  @Test
  void thePoolHasEveryKindOfTip() {
    assertThat(new Topics().all().stream().map(Topic::template).distinct())
        .containsExactlyInAnyOrder("before-after", "explainer", "code-output", "flow", "hierarchy");
  }

  @Test
  void aTopicIsFoundByItsId() {
    final Topics topics = new Topics("test-topics.json");
    assertThat(topics.find("b1")).map(Topic::title).contains("B1");
    assertThat(topics.find("zz")).isEmpty();
  }

  @Test
  void aMissingPoolIsAnError() {
    assertThatThrownBy(() -> new Topics("nope.json")).isInstanceOf(UncheckedIOException.class);
  }

  @Test
  void theConstructorTheAppUsesAddsWhatWasAccepted(
      final @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
    final Proposals proposals = new Proposals(dir);
    proposals.add(
        java.util.List.of(
            new Proposals.Proposal(
                new Topic("extra", "Extra", "p.", "core", 1, "flow"),
                Proposals.State.PROPOSED,
                "2026-12-19")));
    final Topics topics = new Topics(proposals);
    final int size = topics.all().size();
    assertThat(topics.find("extra")).isEmpty();
    proposals.answer("extra", Proposals.State.ACCEPTED);
    assertThat(topics.all()).hasSize(size + 1);
    assertThat(topics.find("extra")).isPresent();
    assertThat(new Topics().all()).hasSize(size);
  }
}
