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

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SuggesterTest {

  private static final LocalDate DAY = LocalDate.of(2026, 12, 18);

  @TempDir Path dir;

  private Topics topics;
  private TipStore store;
  private Suggester suggester;

  @BeforeEach
  void setUp() {
    topics = new Topics("test-topics.json");
    store = new TipStore(dir);
    suggester = new Suggester(topics, store);
  }

  private void used(final String id, final Status status, final String reason) {
    store.save(
        Tip.suggested("t-" + id, topics.find(id).orElseThrow(), DAY.toString())
            .withReason(status, reason));
  }

  @Test
  void theSameDayAndHistoryGiveTheSameTopic() {
    assertThat(suggester.next(DAY)).isEqualTo(suggester.next(DAY)).isPresent();
  }

  @Test
  void aTopicAlreadyMadeOrVetoedIsNeverOfferedAgain() {
    used("a1", Status.VETOED, "");
    used("a2", Status.POSTED, null);
    used("a3", Status.DROPPED, "dull");
    used("a4", Status.DRAWN, null);
    used("b1", Status.SUGGESTED, null);
    assertThat(suggester.next(DAY)).map(Topic::id).contains("c1");
    used("c1", Status.SUGGESTED, null);
    assertThat(suggester.next(DAY)).isEmpty();
  }

  @Test
  void aRunOfTooBasicVetoesRaisesTheLevel() {
    used("a3", Status.VETOED, null);
    used("a1", Status.VETOED, "Too BASIC");
    assertThat(levels()).contains(1);
    used("a2", Status.DROPPED, "too basic, really");
    // Two such vetoes: level 2 or more only.
    assertThat(levels()).containsOnly(2, 3);
  }

  @Test
  void whenNothingIsLeftAtTheWantedLevelAnyTopicWillDo() {
    used("b1", Status.VETOED, "basic");
    used("c1", Status.VETOED, "basic");
    assertThat(levels()).containsOnly(1);
  }

  @Test
  void onlyTheLatestVetoesAreRead() {
    used("a1", Status.VETOED, "basic");
    used("a2", Status.VETOED, "basic");
    for (int i = 0; i < Suggester.RECENT; i++) {
      store.save(
          Tip.suggested("x" + i, topics.find("c1").orElseThrow(), DAY.toString())
              .withReason(Status.VETOED, "wrong"));
    }
    assertThat(levels()).contains(1);
  }

  /** The levels of what is suggested over twenty days. */
  private Set<Integer> levels() {
    final Set<Integer> levels = new HashSet<>();
    for (int i = 0; i < 20; i++) {
      suggester.next(DAY.plusDays(i)).map(Topic::level).ifPresent(levels::add);
    }
    return levels;
  }

  @Test
  void theDayAndTheNumberOfTipsSoFarDecideThePick() {
    used("a1", Status.VETOED, "wrong");
    used("a2", Status.VETOED, "wrong");
    assertThat(suggester.next(LocalDate.of(2026, 12, 19))).map(Topic::id).contains("c1");
    assertThat(suggester.next(LocalDate.of(2026, 12, 20))).map(Topic::id).contains("a4");
  }

  @Test
  void vetoesThatDoNotSayBasicDoNotRaiseTheLevel() {
    used("a1", Status.VETOED, "wrong");
    used("a2", Status.DROPPED, "dull");
    assertThat(levels()).contains(1);
  }

  @Test
  void tipsThatWereNotVetoedSayNothingWhateverTheirReason() {
    used("a1", Status.POSTED, "basic");
    used("a2", Status.DRAWN, "basic");
    assertThat(levels()).contains(1);
  }

  @Test
  void vetoedTipsAloneRaiseTheLevel() {
    used("a1", Status.VETOED, "basic");
    used("a2", Status.VETOED, "basic");
    assertThat(levels()).containsOnly(2, 3);
  }

  @Test
  void droppedTipsAloneRaiseTheLevel() {
    used("a1", Status.DROPPED, "basic");
    used("a2", Status.DROPPED, "basic");
    assertThat(levels()).containsOnly(2, 3);
  }
}
