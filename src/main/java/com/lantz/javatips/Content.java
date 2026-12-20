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

import java.util.List;

/**
 * What a poster says: a headline, the point, a before and an after, a verdict, and the post's text.
 *
 * @param headline one opinionated line
 * @param point the idea in a sentence
 * @param before the left panel
 * @param after the right panel
 * @param verdict the one-line verdict at the bottom
 * @param post the text of the LinkedIn post that goes with the picture
 * @param preview blank, or the Java version whose preview feature the tip uses ("Java 25")
 * @param template the kind of poster: before-after, explainer, code-output, flow or hierarchy
 * @param items the boxes of a flow or a hierarchy poster; empty for the others
 * @param proof a whole Java file, one line each, that runs the poster's code and checks what the
 *     poster claims about it; empty when there is no code to run
 */
public record Content(
    String headline,
    String point,
    Panel before,
    Panel after,
    String verdict,
    String post,
    String preview,
    String template,
    List<Item> items,
    List<String> proof) {

  /** The template of a tip that compares: a mistake and its fix. */
  public static final String BEFORE_AFTER = "before-after";

  /** The template of a tip that explains a feature: an example and how it works. */
  public static final String EXPLAINER = "explainer";

  /** The template of a tip that shows code and what it prints, side by side. */
  public static final String CODE_OUTPUT = "code-output";

  /** The template of a tip that shows steps in a row, joined by arrows. */
  public static final String FLOW = "flow";

  /** The template of a tip that shows a tree of types. */
  public static final String HIERARCHY = "hierarchy";

  /**
   * A poster without a preview marker has a blank one; one without a template compares; one of a
   * diagram has no panels and one of panels has no items.
   */
  public Content {
    preview = preview == null ? "" : preview;
    template = template == null || template.isBlank() ? BEFORE_AFTER : template;
    before = before == null ? new Panel("", false, List.of()) : before;
    after = after == null ? new Panel("", false, List.of()) : after;
    items = items == null ? List.of() : List.copyOf(items);
    proof = proof == null ? List.of() : List.copyOf(proof);
  }

  /** A poster of panels. */
  public Content(
      final String headline,
      final String point,
      final Panel before,
      final Panel after,
      final String verdict,
      final String post,
      final String preview,
      final String template,
      final List<Item> items) {
    this(headline, point, before, after, verdict, post, preview, template, items, List.of());
  }

  public Content(
      final String headline,
      final String point,
      final Panel before,
      final Panel after,
      final String verdict,
      final String post,
      final String preview,
      final String template) {
    this(headline, point, before, after, verdict, post, preview, template, List.of());
  }

  /** A comparing poster. */
  public Content(
      final String headline,
      final String point,
      final Panel before,
      final Panel after,
      final String verdict,
      final String post,
      final String preview) {
    this(headline, point, before, after, verdict, post, preview, BEFORE_AFTER);
  }

  /** The same poster, made from a topic of another template. */
  public Content withTemplate(final String other) {
    return new Content(headline, point, before, after, verdict, post, preview, other, items, proof);
  }

  /** This poster with another proof program. */
  public Content withProof(final List<String> lines) {
    return new Content(
        headline, point, before, after, verdict, post, preview, template, items, lines);
  }

  /** Whether the poster is a diagram of boxes (a flow or a hierarchy) and not two panels. */
  public boolean diagram() {
    return FLOW.equals(template) || HIERARCHY.equals(template);
  }

  /**
   * One box of a diagram.
   *
   * @param label what the box says
   * @param note a line under it (a flow's steps); blank in a hierarchy
   * @param depth in a hierarchy, 0 for the root and one more for each level down; unused in a flow
   */
  public record Item(String label, String note, int depth) {

    public Item {
      label = label == null ? "" : label;
      note = note == null ? "" : note;
    }
  }

  /**
   * One panel of the poster.
   *
   * @param label its title ("Before", "Broken")
   * @param code whether its lines are Java members that compile, set in a monospaced font
   * @param lines what it shows, one line each
   */
  public record Panel(String label, boolean code, List<String> lines) {

    public Panel {
      lines = List.copyOf(lines);
    }
  }
}
