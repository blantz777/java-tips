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
 */
public record Content(
    String headline,
    String point,
    Panel before,
    Panel after,
    String verdict,
    String post,
    String preview) {

  /** A poster without a preview marker has a blank one. */
  public Content {
    preview = preview == null ? "" : preview;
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
