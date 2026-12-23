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

/** Where a tip is in the day's round. */
public enum Status {
  /** Proposed, waiting for the user to accept or veto it. */
  SUGGESTED,
  /** Vetoed as a suggestion: never offered again. */
  VETOED,
  /** Accepted; the model is writing it and the poster is being made. */
  WRITING,
  /** Written and checked: the poster is ready to look at. */
  DRAWN,
  /** The writing failed; it can be tried again. */
  FAILED,
  /** The poster was vetoed and the tip dropped: never offered again. */
  DROPPED,
  /** Posted by the user. */
  POSTED
}
