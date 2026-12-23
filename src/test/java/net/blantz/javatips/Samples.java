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

import java.util.List;

/** Contents and replies for tests. */
final class Samples {

  static final String GOOD_JSON =
      """
      {"headline": "Prefer List.of to Arrays.asList", "point": "List.of is immutable.",
       "before": {"label": "Before", "code": true,
                  "lines": ["static List<String> a() { return null; }"]},
       "after": {"label": "After", "code": false, "lines": ["List.of is immutable and null-hostile."]},
       "verdict": "Say what you mean.", "post": "A short post.", "preview": ""}
      """;

  private Samples() {}

  static Content content() {
    return new Content(
        "Prefer List.of to Arrays.asList",
        "List.of is immutable.",
        new Content.Panel("Before", true, List.of("static int one() { return 1; }")),
        new Content.Panel("After", false, List.of("It is immutable.")),
        "Say what you mean.",
        "A short post.",
        "");
  }

  static Content content(final String preview) {
    final Content c = content();
    return new Content(
        c.headline(), c.point(), c.before(), c.after(), c.verdict(), c.post(), preview);
  }

  static Topic topic() {
    return new Topic("a1", "A one", "The point.", "core", 1, "before-after");
  }
}
