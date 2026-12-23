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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProposalsTest {

  @TempDir Path dir;

  private static Proposals.Proposal proposal(final String id) {
    return new Proposals.Proposal(
        new Topic(id, "Title " + id, "A point.", "core", 2, "flow"),
        Proposals.State.PROPOSED,
        "2026-12-19");
  }

  @Test
  void answersAreKeptAndSeparatedByState() {
    final Proposals proposals = new Proposals(dir);
    proposals.add(List.of(proposal("x"), proposal("y"), proposal("z")));
    assertThat(proposals.pending()).hasSize(3);
    assertThat(proposals.answer("x", Proposals.State.ACCEPTED).state())
        .isEqualTo(Proposals.State.ACCEPTED);
    proposals.answer("y", Proposals.State.REJECTED);
    assertThat(proposals.pending()).extracting(p -> p.topic().id()).containsExactly("z");
    assertThat(proposals.accepted()).extracting(Topic::id).containsExactly("x");
    assertThat(proposals.all()).hasSize(3);
  }

  @Test
  void whatWasAnsweredStaysAfterARestart() {
    final Proposals proposals = new Proposals(dir);
    proposals.add(List.of(proposal("x"), proposal("y")));
    proposals.answer("x", Proposals.State.ACCEPTED);
    final Proposals again = new Proposals(dir);
    assertThat(again.accepted()).extracting(Topic::id).containsExactly("x");
    assertThat(again.pending()).extracting(p -> p.topic().id()).containsExactly("y");
    assertThat(again.all().getFirst().topic())
        .isEqualTo(new Topic("x", "Title x", "A point.", "core", 2, "flow"));
  }

  @Test
  void anAnswerNeedsAnOpenProposal() {
    final Proposals proposals = new Proposals(dir);
    proposals.add(List.of(proposal("x")));
    proposals.answer("x", Proposals.State.REJECTED);
    assertThatThrownBy(() -> proposals.answer("x", Proposals.State.ACCEPTED))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("answered already");
    assertThatThrownBy(() -> proposals.answer("nope", Proposals.State.ACCEPTED))
        .isInstanceOf(NoSuchElementException.class)
        .hasMessageContaining("nope");
    assertThat(proposals.accepted()).isEmpty();
  }

  @Test
  void aFileThatCannotBeReadOrWrittenIsReported() throws Exception {
    Files.writeString(dir.resolve("proposals.json"), "not json");
    assertThatThrownBy(() -> new Proposals(dir))
        .isInstanceOf(UncheckedIOException.class)
        .hasMessageContaining("can't be read");
    final Path other = Files.createTempDirectory(dir, "w");
    final Proposals proposals = new Proposals(other);
    Files.createDirectory(other.resolve("proposals.json.tmp"));
    Files.writeString(other.resolve("proposals.json.tmp").resolve("f"), "x");
    assertThatThrownBy(() -> proposals.add(List.of(proposal("x"))))
        .isInstanceOf(UncheckedIOException.class)
        .hasMessageContaining("can't be saved");
  }

  @Test
  void theConfiguredDirectoryIsUsed() {
    final Proposals proposals =
        new Proposals(
            new JavaTipsProperties(dir.toString(), "http://x", "w", 1, "low", "c", 1, "false", 1));
    proposals.add(List.of(proposal("x")));
    assertThat(dir.resolve("proposals.json")).exists();
  }
}
