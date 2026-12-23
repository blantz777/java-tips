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

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Draws a tip's poster in Java2D (portrait 4:5): a headline, the point, two panels one over the
 * other, or a diagram, and a verdict. Every word is set by the app, so it is sharp and the posters
 * share one look.
 */
@Component
public class Poster {

  static final int WIDTH = 1200;
  static final int HEIGHT = 1500;

  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final int MARGIN = 48;
  private static final int PANEL_TOP = 300;
  static final int PANEL_HEIGHT = HEIGHT - PANEL_TOP - 150;
  static final int GAP = 30;
  static final int PANEL_WIDTH = WIDTH - 2 * MARGIN;
  static final int BAR = 56;
  private static final String BULLET = "• ";
  private static final String CONTINUED = "   ";

  /** The largest type of a panel whose code would be wrapped in a larger one. */
  static final int MAX_TYPE = 26;

  /** The largest type of a panel: for the few lines that fit it whole. */
  static final int BIG_TYPE = 32;

  static final int MIN_TYPE = 12;

  /** The least type of a panel that reads well on a phone. */
  static final int READABLE = 20;

  private static final Color INK = new Color(0xF1F5F9);
  private static final Color MUTED = new Color(0x94A3B8);
  private static final Color CARD = new Color(0x1E293B);
  private static final Color BEFORE = new Color(0xDC2626);
  private static final Color AFTER = new Color(0x16A34A);
  private static final Color EXAMPLE = new Color(0x2563EB);
  private static final Color EXPLANATION = new Color(0x0D9488);
  private static final Color BADGE = new Color(0xF59E0B);
  private static final Color[] DEPTH = {
    new Color(0x2563EB), new Color(0x0D9488), new Color(0x7C3AED), new Color(0xDB2777)
  };
  private static final int DIAGRAM_PAD = 24;
  private static final int LABEL_PAD = 8;
  private static final int ARROW = 48;
  private static final int FLOW_BOX = 150;
  private static final int FLOW_WIDTH = 360;
  private static final int FLOW_GAP = 32;
  private static final int TREE_BOX = 84;
  private static final int TREE_GAP = 18;
  private static final int TREE_STEP = 96;
  private static final int TREE_WIDTH = 460;

  private static final Font TEXT = face("NotoSans-Regular.ttf");
  private static final Font STRONG = face("NotoSans-Bold.ttf");
  private static final Font CODE = face("JetBrainsMono-Medium.ttf");

  /**
   * A font file of the app's own (`/fonts`), so a poster looks the same on every host: a container
   * has only the fonts its image brings.
   */
  static Font face(final String file) {
    try (InputStream in = Poster.class.getResourceAsStream("/fonts/" + file)) {
      if (in == null) throw new IllegalStateException("no font " + file);
      return Font.createFont(Font.TRUETYPE_FONT, in);
    } catch (final IOException | FontFormatException e) {
      throw new IllegalStateException("font " + file + " cannot be read", e);
    }
  }

  /** The poster's type: its code face for monospaced, else its text face, bold or regular. */
  static Font type(final String family, final int style, final int size) {
    final Font face = Font.MONOSPACED.equals(family) ? CODE : style == Font.BOLD ? STRONG : TEXT;
    return face.deriveFont((float) size);
  }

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
      int y = text(g, content.headline(), type(Font.SANS_SERIF, Font.BOLD, 46), INK, 110, 2);
      text(g, content.point(), type(Font.SANS_SERIF, Font.PLAIN, 24), MUTED, y + 12, 2);
      if (Content.FLOW.equals(content.template())) {
        flow(g, content.items());
      } else if (Content.HIERARCHY.equals(content.template())) {
        hierarchy(g, content.items());
      } else {
        // Both panels share a type size: the one the more crowded of them fits.
        final int size = stackSize(g, content.before(), content.after());
        final boolean explainer =
            Content.EXPLAINER.equals(content.template())
                || Content.CODE_OUTPUT.equals(content.template());
        // One over the other, each as tall as its lines need; what is left over is shared.
        final int height = firstHeight(g, content.before(), content.after(), size);
        panel(g, PANEL_TOP, height, content.before(), explainer ? EXAMPLE : BEFORE, size);
        panel(
            g,
            PANEL_TOP + height + GAP,
            PANEL_HEIGHT - GAP - height,
            content.after(),
            explainer ? EXPLANATION : AFTER,
            size);
      }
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
      final int top,
      final int height,
      final Content.Panel panel,
      final Color accent,
      final int size) {
    final int x = MARGIN;
    g.setColor(CARD);
    g.fillRoundRect(x, top, PANEL_WIDTH, height, 24, 24);
    g.setColor(accent);
    g.fillRoundRect(x, top, PANEL_WIDTH, BAR, 24, 24);
    g.fillRect(x, top + BAR / 2, PANEL_WIDTH, BAR / 2);
    g.setFont(type(Font.SANS_SERIF, Font.BOLD, 28));
    g.setColor(Color.WHITE);
    g.drawString(panel.label(), x + 20, top + 38);
    g.setColor(INK);
    final String family = panel.code() ? Font.MONOSPACED : Font.SANS_SERIF;
    final List<String> shown = shown(g, panel, family, size);
    final FontMetrics metrics = g.getFontMetrics();
    int y = top + BAR + 20 + metrics.getAscent();
    for (final String part : shown) {
      g.drawString(part, x + 20, y);
      y += lineHeight(metrics);
    }
  }

  /** The height a panel needs for its bar and its lines in a type size. */
  static int needs(final Graphics2D g, final Content.Panel panel, final int size) {
    final String family = panel.code() ? Font.MONOSPACED : Font.SANS_SERIF;
    final int rows = shown(g, panel, family, size).size();
    return BAR + 40 + rows * lineHeight(g.getFontMetrics());
  }

  /**
   * The height of the upper of two panels: what its lines need and half of what the two leave over,
   * so the pair fills the poster; nothing more when they do not fit.
   */
  static int firstHeight(
      final Graphics2D g, final Content.Panel first, final Content.Panel second, final int size) {
    final int needed = needs(g, first, size);
    return needed + Math.max(0, PANEL_HEIGHT - GAP - needed - needs(g, second, size)) / 2;
  }

  /** The largest type size in which two panels, one over the other, fit the poster. */
  static int stackSize(final Graphics2D g, final Content.Panel first, final Content.Panel second) {
    int size = BIG_TYPE;
    while (size > MIN_TYPE
        && (needs(g, first, size) + needs(g, second, size) > PANEL_HEIGHT - GAP
            || size > MAX_TYPE && (wraps(g, first, size) || wraps(g, second, size)))) {
      size--;
    }
    return size;
  }

  /** The type size a poster's two panels are set in. */
  static int typeSize(final Content.Panel first, final Content.Panel second) {
    final Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();
    try {
      return stackSize(g, first, second);
    } finally {
      g.dispose();
    }
  }

  /** Whether a line of a panel's code is too wide for it in a type size, and so is broken. */
  static boolean wraps(final Graphics2D g, final Content.Panel panel, final int size) {
    return panel.code() && shown(g, panel, Font.MONOSPACED, size).size() > panel.lines().size();
  }

  /** The lines a panel shows in a type size: as written for code, wrapped for sentences. */
  static List<String> shown(
      final Graphics2D g, final Content.Panel panel, final String family, final int size) {
    g.setFont(type(family, Font.PLAIN, size));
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

  static int lineHeight(final FontMetrics metrics) {
    return (int) (metrics.getHeight() * 1.15);
  }

  /** Steps from top to bottom, joined by arrows, each with its note beside it. */
  private static void flow(final Graphics2D g, final List<Content.Item> items) {
    final int count = items.size();
    final int room = PANEL_HEIGHT - 2 * DIAGRAM_PAD;
    final int box = Math.min(FLOW_BOX, (room - (count - 1) * ARROW) / count);
    final int top = PANEL_TOP + (PANEL_HEIGHT - count * box - (count - 1) * ARROW) / 2;
    final int left = MARGIN + DIAGRAM_PAD;
    final int beside = PANEL_WIDTH - 2 * DIAGRAM_PAD - FLOW_WIDTH - FLOW_GAP;
    card(g);
    // The boxes share a type size, and so do the notes: the one the most crowded of each fits.
    final int labels =
        items.stream()
            .mapToInt(
                i -> textSize(g, i.label(), Font.BOLD, FLOW_WIDTH - 2 * LABEL_PAD, box - 12, 30))
            .min()
            .orElse(MIN_TYPE);
    final int notes =
        items.stream()
            .mapToInt(i -> textSize(g, i.note(), Font.PLAIN, beside, box, 28))
            .min()
            .orElse(MIN_TYPE);
    for (int i = 0; i < count; i++) {
      final Content.Item item = items.get(i);
      final int y = top + i * (box + ARROW);
      g.setColor(DEPTH[i % DEPTH.length]);
      g.fillRoundRect(left, y, FLOW_WIDTH, box, 20, 20);
      label(g, item.label(), left, y, FLOW_WIDTH, box, Color.WHITE, labels);
      note(g, item.note(), left + FLOW_WIDTH + FLOW_GAP, y, beside, box, notes);
      if (i > 0) arrow(g, left + FLOW_WIDTH / 2, y - ARROW, ARROW);
    }
  }

  /** A tree as an outline: a box a row, the root on top, each child indented under its parent. */
  private static void hierarchy(final Graphics2D g, final List<Content.Item> items) {
    final int count = items.size();
    final int[] parent = new int[count];
    final int[] level = new int[count];
    final int[] stack = new int[count + 1];
    int deepest = 0;
    for (int i = 0; i < count; i++) {
      final int depth = Math.min(Math.max(items.get(i).depth(), 0), i);
      parent[i] = depth == 0 ? -1 : stack[depth - 1];
      level[i] = depth;
      stack[depth] = i;
      deepest = Math.max(deepest, depth);
    }
    final int room = PANEL_HEIGHT - 2 * DIAGRAM_PAD;
    final int box = Math.min(TREE_BOX, (room - (count - 1) * TREE_GAP) / count);
    final int row = box + TREE_GAP;
    final int top = PANEL_TOP + (PANEL_HEIGHT - count * box - (count - 1) * TREE_GAP) / 2;
    final int left = MARGIN + (PANEL_WIDTH - TREE_WIDTH - deepest * TREE_STEP) / 2;
    card(g);
    g.setColor(MUTED);
    g.setStroke(new java.awt.BasicStroke(3f));
    for (int i = 0; i < count; i++) {
      if (parent[i] < 0) continue;
      // Down from under the parent, then across to the middle of the child's left side.
      final int px = left + level[parent[i]] * TREE_STEP + TREE_STEP / 2;
      final int mid = top + i * row + box / 2;
      g.drawLine(px, top + parent[i] * row + box, px, mid);
      g.drawLine(px, mid, left + level[i] * TREE_STEP, mid);
    }
    final int labels =
        items.stream()
            .mapToInt(
                i -> textSize(g, i.label(), Font.BOLD, TREE_WIDTH - 2 * LABEL_PAD, box - 12, 28))
            .min()
            .orElse(MIN_TYPE);
    for (int i = 0; i < count; i++) {
      final int x = left + level[i] * TREE_STEP;
      final int y = top + i * row;
      g.setColor(DEPTH[level[i] % DEPTH.length]);
      g.fillRoundRect(x, y, TREE_WIDTH, box, 16, 16);
      label(g, items.get(i).label(), x, y, TREE_WIDTH, box, Color.WHITE, labels);
    }
  }

  private static void card(final Graphics2D g) {
    g.setColor(CARD);
    g.fillRoundRect(MARGIN, PANEL_TOP, WIDTH - 2 * MARGIN, PANEL_HEIGHT, 24, 24);
  }

  private static void arrow(final Graphics2D g, final int x, final int y, final int length) {
    g.setColor(MUTED);
    g.setStroke(new java.awt.BasicStroke(4f));
    g.drawLine(x, y + 6, x, y + length - 12);
    g.fillPolygon(
        new int[] {x, x - 9, x + 9},
        new int[] {y + length - 4, y + length - 16, y + length - 16},
        3);
  }

  /** The lines a box's label is broken into: its width less a margin on each side. */
  static List<String> labelLines(final FontMetrics metrics, final String text, final int width) {
    return wrap(text, metrics, width - 2 * LABEL_PAD);
  }

  /** A box's label, bold, centred, in the largest type that fits its box in as many lines. */
  private static void label(
      final Graphics2D g,
      final String text,
      final int x,
      final int y,
      final int width,
      final int height,
      final Color color,
      final int size) {
    g.setFont(type(Font.SANS_SERIF, Font.BOLD, size));
    final FontMetrics metrics = g.getFontMetrics();
    final List<String> lines = labelLines(metrics, text, width);
    final int block = lines.size() * metrics.getHeight();
    int at = y + (height - block) / 2 + metrics.getAscent();
    g.setColor(color);
    for (final String line : lines) {
      g.drawString(line, x + (width - metrics.stringWidth(line)) / 2, at);
      at += metrics.getHeight();
    }
  }

  /** A step's note beside its box, centred on it. */
  private static void note(
      final Graphics2D g,
      final String text,
      final int x,
      final int y,
      final int width,
      final int height,
      final int size) {
    g.setFont(type(Font.SANS_SERIF, Font.PLAIN, size));
    final FontMetrics metrics = g.getFontMetrics();
    g.setColor(INK);
    final List<String> lines = wrap(text, metrics, width);
    int at = y + (height - lines.size() * metrics.getHeight()) / 2 + metrics.getAscent();
    for (final String line : lines) {
      g.drawString(line, x, at);
      at += metrics.getHeight();
    }
  }

  /** The largest type size up to {@code max} in which the wrapped text fits a width and height. */
  static int textSize(
      final Graphics2D g,
      final String text,
      final int style,
      final int width,
      final int height,
      final int max) {
    int size = max;
    while (size > MIN_TYPE) {
      g.setFont(type(Font.SANS_SERIF, style, size));
      final FontMetrics metrics = g.getFontMetrics();
      final List<String> lines = wrap(text, metrics, width);
      final boolean wide = lines.stream().anyMatch(l -> metrics.stringWidth(l) > width);
      if (!wide && lines.size() * metrics.getHeight() <= height) break;
      size--;
    }
    return size;
  }

  private static void verdict(final Graphics2D g, final String verdict) {
    final int top = PANEL_TOP + PANEL_HEIGHT + 30;
    g.setColor(new Color(0x334155));
    g.fillRoundRect(MARGIN, top, WIDTH - 2 * MARGIN, 72, 24, 24);
    g.setColor(INK);
    int size = 30;
    g.setFont(type(Font.SANS_SERIF, Font.BOLD, size));
    while (size > MIN_TYPE && g.getFontMetrics().stringWidth(verdict) > WIDTH - 2 * MARGIN - 48) {
      size--;
      g.setFont(type(Font.SANS_SERIF, Font.BOLD, size));
    }
    final FontMetrics metrics = g.getFontMetrics();
    g.drawString(verdict, MARGIN + 24, top + (72 + metrics.getAscent() - metrics.getDescent()) / 2);
  }

  private static void badge(final Graphics2D g, final String label) {
    g.setFont(type(Font.SANS_SERIF, Font.BOLD, 22));
    final FontMetrics metrics = g.getFontMetrics();
    final int w = metrics.stringWidth(label) + 32;
    g.setColor(BADGE);
    g.fillRoundRect(WIDTH - MARGIN - w, 24, w, 40, 20, 20);
    g.setColor(Color.BLACK);
    g.drawString(label, WIDTH - MARGIN - w + 16, 24 + 28);
  }
}
