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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TipStoreTest {

  @TempDir Path dir;

  private static Tip tip(final String id) {
    return Tip.suggested(id, Samples.topic(), "2026-12-18");
  }

  @Test
  void tipsAreKeptAndFoundAndReplaced() {
    final TipStore store = new TipStore(dir);
    assertThat(store.all()).isEmpty();
    store.save(tip("one"));
    store.save(tip("two"));
    store.save(tip("one").with(Status.VETOED));
    assertThat(store.all()).extracting(Tip::id).containsExactly("one", "two");
    assertThat(store.find("one")).map(Tip::status).contains(Status.VETOED);
    assertThat(store.find("none")).isEmpty();
  }

  @Test
  void theyComeBackWhenTheAppStartsAgain() {
    final TipStore first = new TipStore(dir);
    first.save(
        tip("one")
            .withContent(Status.DRAWN, Samples.content("Java 25"), "note")
            .withPosterVeto("dull"));
    final Tip back = new TipStore(dir).find("one").orElseThrow();
    assertThat(back.status()).isEqualTo(Status.DRAWN);
    assertThat(back.content()).isEqualTo(Samples.content("Java 25"));
    assertThat(back.problem()).isEqualTo("note");
    assertThat(back.posterVetoes()).containsExactly("dull");
  }

  @Test
  void aBrokenFileIsAnErrorNotAnEmptyList() throws IOException {
    Files.writeString(dir.resolve("tips.json"), "not json");
    assertThatThrownBy(() -> new TipStore(dir)).isInstanceOf(UncheckedIOException.class);
  }

  @Test
  void aFailedSaveIsAnError() throws IOException {
    final Path sub = Files.createDirectory(dir.resolve("data"));
    final TipStore store = new TipStore(sub);
    Files.delete(sub);
    assertThatThrownBy(() -> store.save(tip("one"))).isInstanceOf(UncheckedIOException.class);
  }

  @Test
  void theSettingsGiveTheFolder() {
    final TipStore store =
        new TipStore(
            new JavaTipsProperties(dir.toString(), "http://x", "w", 1, "low", "c", 1, "false", 5));
    store.save(tip("one"));
    assertThat(dir.resolve("tips.json")).exists();
  }
}
