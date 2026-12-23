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

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ContentTest {

  @Test
  void aContentWithoutATemplateComparesAndOneWithoutAPreviewHasABlankOne() {
    final Content c = Samples.content();
    assertThat(c.template()).isEqualTo(Content.BEFORE_AFTER);
    final Content blank =
        new Content(
            c.headline(), c.point(), c.before(), c.after(), c.verdict(), c.post(), null, " ");
    assertThat(blank.template()).isEqualTo(Content.BEFORE_AFTER);
    assertThat(blank.preview()).isEmpty();
  }

  @Test
  void aTemplateIsKeptAndCanBeChanged() {
    final Content explainer = Samples.content().withTemplate(Content.EXPLAINER);
    assertThat(explainer.template()).isEqualTo(Content.EXPLAINER);
    assertThat(explainer.withTemplate(Content.BEFORE_AFTER).template())
        .isEqualTo(Content.BEFORE_AFTER);
  }

  @Test
  void aTipStoredBeforeTemplatesExistedStillReads() throws Exception {
    final ObjectMapper mapper = new ObjectMapper();
    final String old =
        mapper.writeValueAsString(Samples.content()).replace(",\"template\":\"before-after\"", "");
    assertThat(old).doesNotContain("template");
    assertThat(mapper.readValue(old, Content.class).template()).isEqualTo(Content.BEFORE_AFTER);
  }

  @Test
  void aBoxWithoutALabelOrNoteHasBlankOnes() {
    final Content.Item item = new Content.Item(null, null, 2);
    assertThat(item.label()).isEmpty();
    assertThat(item.note()).isEmpty();
    assertThat(item.depth()).isEqualTo(2);
    assertThat(new Content.Item("L", "N", 0).label()).isEqualTo("L");
    assertThat(new Content.Item("L", "N", 0).note()).isEqualTo("N");
  }

  @Test
  void aProofIsKeptCopiedAndCanBeChangedAndAContentWithoutOneHasNone() throws Exception {
    final Content c = Samples.content();
    assertThat(c.proof()).isEmpty();
    final java.util.List<String> lines =
        new java.util.ArrayList<>(java.util.List.of("class Proof {", "}"));
    final Content proved = c.withProof(lines);
    lines.clear();
    assertThat(proved.proof()).containsExactly("class Proof {", "}");
    assertThat(proved.withTemplate(Content.EXPLAINER).proof())
        .containsExactly("class Proof {", "}");
    assertThat(proved.withProof(java.util.List.of()).proof()).isEmpty();
    final ObjectMapper mapper = new ObjectMapper();
    final String stored = mapper.writeValueAsString(proved);
    assertThat(mapper.readValue(stored, Content.class).proof())
        .containsExactly("class Proof {", "}");
    final String old = stored.replaceAll(",\"proof\":\\[.*?\\]", "");
    assertThat(old).doesNotContain("proof");
    assertThat(mapper.readValue(old, Content.class).proof()).isEmpty();
    assertThat(
            new Content(
                    c.headline(),
                    c.point(),
                    c.before(),
                    c.after(),
                    c.verdict(),
                    c.post(),
                    "",
                    "flow",
                    java.util.List.of(),
                    null)
                .proof())
        .isEmpty();
  }
}
