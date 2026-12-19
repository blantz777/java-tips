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

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Draws a tip's poster in Java2D (landscape 4:3): a headline, the point, two panels side by side
 * and a verdict. Every word is set by the app, so it is sharp and the posters share one look.
 */
@Component
public class Poster {

  static final int WIDTH = 1200;
  static final int HEIGHT = 900;

  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final int MARGIN = 48;
  private static final int PANEL_TOP = 300;
  private static final int PANEL_HEIGHT = 450;
  private static final int PANEL_WIDTH = (WIDTH - 3 * MARGIN) / 2;
  private static final int BAR = 56;
  private static final String BULLET = "• ";
  private static final String CONTINUED = "   ";
  private static final int MAX_TYPE = 24;
  private static final int MIN_TYPE = 12;
  private static final Color INK = new Color(0xF1F5F9);
  private static final Color MUTED = new Color(0x94A3B8);
  private static final Color CARD = new Color(0x1E293B);
  private static final Color BEFORE = new Color(0xDC2626);
  private static final Color AFTER = new Color(0x16A34A);
  private static final Color EXAMPLE = new Color(0x2563EB);
  private static final Color EXPLANATION = new Color(0x0D9488);
  private static final Color BADGE = new Color(0xF59E0B);

  /** The poster as a PNG. */
  public byte[] png(final Content content) {
    final BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    final Graphics2D g = image.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setPaint(new GradientPaint(0, 0, new Color(0x0F172A), 0, HEIGHT, new Color(0x1E1B4B)));
      g.fillRect(0, 0, WIDTH, HEIGHT);
      int y = text(g, content.headline(), new Font(Font.SANS_SERIF, Font.BOLD, 46), INK, 110, 2);
      text(g, content.point(), new Font(Font.SANS_SERIF, Font.PLAIN, 24), MUTED, y + 12, 2);
      // Both panels share a type size: the one the more crowded of them fits.
      final int size = Math.min(fitSize(g, content.before()), fitSize(g, content.after()));
      final boolean explainer = Content.EXPLAINER.equals(content.template());
      panel(g, MARGIN, content.before(), explainer ? EXAMPLE : BEFORE, size);
      panel(g, 2 * MARGIN + PANEL_WIDTH, content.after(), explainer ? EXPLANATION : AFTER, size);
      verdict(g, content.verdict());
      if (!content.preview().isBlank()) badge(g, "Preview in " + content.preview());
    } finally {
      g.dispose();
    }
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", out);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  /** Lines of text no wider than a width, broken at spaces; a word wider than it is kept whole. */
  static List<String> wrap(final String text, final FontMetrics metrics, final int width) {
    final List<String> lines = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (final String word : SPACES.splitAsStream(text.strip()).toList()) {
      if (!line.isEmpty() && metrics.stringWidth(line + " " + word) > width) {
        lines.add(line.toString());
        line = new StringBuilder();
      }
      if (!line.isEmpty()) line.append(' ');
      line.append(word);
    }
    lines.add(line.toString());
    return lines;
  }

  /**
   * A line of code no wider than a width: a longer one is broken at its last space that fits, and
   * the rest is indented four more spaces; with no space to break at, it is cut where it must be.
   */
  static List<String> wrapCode(final String code, final FontMetrics metrics, final int width) {
    final List<String> lines = new ArrayList<>();
    final String indent = code.substring(0, code.length() - code.stripLeading().length());
    String rest = code;
    while (metrics.stringWidth(rest) > width) {
      int cut = rest.length();
      while (cut > 1 && metrics.stringWidth(rest.substring(0, cut)) > width) cut--;
      final int lead = rest.length() - rest.stripLeading().length();
      final int space = rest.lastIndexOf(' ', cut);
      final int at = space > lead ? space : cut;
      lines.add(rest.substring(0, at).stripTrailing());
      rest = indent + "    " + rest.substring(at).strip();
    }
    lines.add(rest);
    return lines;
  }

  /** Draws wrapped text with its baseline of the first line at {@code y}; returns the next y. */
  private static int text(
      final Graphics2D g,
      final String text,
      final Font font,
      final Color color,
      final int y,
      final int maxLines) {
    g.setFont(font);
    g.setColor(color);
    final FontMetrics metrics = g.getFontMetrics();
    int at = y;
    for (final String line :
        wrap(text, metrics, WIDTH - 2 * MARGIN).stream().limit(maxLines).toList()) {
      g.drawString(line, MARGIN, at);
      at += metrics.getHeight();
    }
    return at;
  }

  private static void panel(
      final Graphics2D g,
      final int x,
      final Content.Panel panel,
      final Color accent,
      final int size) {
    g.setColor(CARD);
    g.fillRoundRect(x, PANEL_TOP, PANEL_WIDTH, PANEL_HEIGHT, 24, 24);
    g.setColor(accent);
    g.fillRoundRect(x, PANEL_TOP, PANEL_WIDTH, BAR, 24, 24);
    g.fillRect(x, PANEL_TOP + BAR / 2, PANEL_WIDTH, BAR / 2);
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
    g.setColor(Color.WHITE);
    g.drawString(panel.label(), x + 20, PANEL_TOP + 38);
    g.setColor(INK);
    final String family = panel.code() ? Font.MONOSPACED : Font.SANS_SERIF;
    final List<String> shown = shown(g, panel, family, size);
    final FontMetrics metrics = g.getFontMetrics();
    int y = PANEL_TOP + BAR + 20 + metrics.getAscent();
    for (final String part : shown) {
      g.drawString(part, x + 20, y);
      y += lineHeight(metrics);
    }
  }

  /** The largest type size in which a panel's lines (wrapped, if sentences) fit it. */
  private static int fitSize(final Graphics2D g, final Content.Panel panel) {
    final String family = panel.code() ? Font.MONOSPACED : Font.SANS_SERIF;
    int size = MAX_TYPE;
    while (size > MIN_TYPE && !fits(g, panel, shown(g, panel, family, size))) {
      size--;
    }
    return size;
  }

  /** The lines a panel shows in a type size: as written for code, wrapped for sentences. */
  private static List<String> shown(
      final Graphics2D g, final Content.Panel panel, final String family, final int size) {
    g.setFont(new Font(family, Font.PLAIN, size));
    final FontMetrics metrics = g.getFontMetrics();
    if (panel.code()) {
      return panel.lines().stream()
          .flatMap(line -> wrapCode(line, metrics, PANEL_WIDTH - 40).stream())
          .toList();
    }
    final int indent = metrics.stringWidth(BULLET);
    return panel.lines().stream()
        .flatMap(
            line -> {
              final List<String> parts = wrap(line, metrics, PANEL_WIDTH - 40 - indent);
              return IntStream.range(0, parts.size())
                  .mapToObj(i -> (i == 0 ? BULLET : CONTINUED) + parts.get(i));
            })
        .toList();
  }

  private static boolean fits(
      final Graphics2D g, final Content.Panel panel, final List<String> shown) {
    final FontMetrics metrics = g.getFontMetrics();
    final boolean wide =
        panel.code() && shown.stream().anyMatch(l -> metrics.stringWidth(l) > PANEL_WIDTH - 40);
    return !wide && shown.size() * lineHeight(metrics) <= PANEL_HEIGHT - BAR - 40;
  }

  private static int lineHeight(final FontMetrics metrics) {
    return (int) (metrics.getHeight() * 1.15);
  }

  private static void verdict(final Graphics2D g, final String verdict) {
    final int top = PANEL_TOP + PANEL_HEIGHT + 30;
    g.setColor(new Color(0x334155));
    g.fillRoundRect(MARGIN, top, WIDTH - 2 * MARGIN, 72, 24, 24);
    g.setColor(INK);
    int size = 30;
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
    while (size > MIN_TYPE && g.getFontMetrics().stringWidth(verdict) > WIDTH - 2 * MARGIN - 48) {
      size--;
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
    }
    final FontMetrics metrics = g.getFontMetrics();
    g.drawString(verdict, MARGIN + 24, top + (72 + metrics.getAscent() - metrics.getDescent()) / 2);
  }

  private static void badge(final Graphics2D g, final String label) {
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
    final FontMetrics metrics = g.getFontMetrics();
    final int w = metrics.stringWidth(label) + 32;
    g.setColor(BADGE);
    g.fillRoundRect(WIDTH - MARGIN - w, 24, w, 40, 20, 20);
    g.setColor(Color.BLACK);
    g.drawString(label, WIDTH - MARGIN - w + 16, 24 + 28);
  }
}
