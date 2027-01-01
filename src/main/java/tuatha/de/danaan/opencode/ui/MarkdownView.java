/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import laevatain.component.ARXButton;
import laevatain.component.ARXLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.terminal.ui.TerminalFonts;

/**
 * Renders Markdown into themed Swing components without an external Markdown library. Paragraphs,
 * headings and lists share one selectable {@link JTextPane}; code blocks become monospace boxes
 * with a copy button and tables become a grid. While text streams, the existing components are
 * updated in place as long as the block structure stays the same, so the view height does not
 * collapse and the conversation scroll position stays steady.
 */
public final class MarkdownView extends JPanel {

    private static final String LINK_ATTRIBUTE = "opencode.markdown.link";

    private String markdown = "";

    private final List<Rendered> rendered = new ArrayList<>();

    private String structureSignature = "";

    public MarkdownView() {
        super(new MigLayout("insets 0, gap 5, wrap 1, fillx, hideMode 3"));
        setOpaque(false);
    }

    /** Replaces the rendered Markdown. Rendering is skipped when the text is unchanged. */
    public void setMarkdown(String markdown) {
        String value = markdown == null ? "" : markdown;
        if (value.equals(this.markdown)) {
            return;
        }
        this.markdown = value;
        render();
    }

    private void render() {
        if (markdown.isBlank()) {
            removeAll();
            rendered.clear();
            structureSignature = "";
            revalidate();
            repaint();
            return;
        }
        List<Block> blocks = parseBlocks(lines(markdown));
        List<Rendered> next = layout(blocks);
        String signature = signature(next);
        if (signature.equals(structureSignature) && next.size() == rendered.size()) {
            for (int i = 0; i < next.size(); i++) {
                rendered.get(i).update(next.get(i));
            }
            revalidate();
            repaint();
            return;
        }
        removeAll();
        rendered.clear();
        for (Rendered item : next) {
            item.build();
            rendered.add(item);
            add(item.component(), "growx, wmin 0");
        }
        structureSignature = signature;
        revalidate();
        repaint();
    }

    private static boolean isFlow(Block block) {
        return block instanceof HeadingBlock || block instanceof ParagraphBlock || block instanceof ListBlock
                || block instanceof QuoteBlock;
    }

    private List<Rendered> layout(List<Block> blocks) {
        List<Rendered> result = new ArrayList<>();
        int i = 0;
        while (i < blocks.size()) {
            Block block = blocks.get(i);
            if (isFlow(block)) {
                List<Block> group = new ArrayList<>();
                while (i < blocks.size() && isFlow(blocks.get(i))) {
                    group.add(blocks.get(i++));
                }
                result.add(new FlowRendered(group));
            } else if (block instanceof CodeBlock code) {
                result.add(new CodeRendered(code.language(), code.code()));
                i++;
            } else if (block instanceof TableData table) {
                result.add(new TableRendered(table));
                i++;
            } else if (block instanceof RuleBlock) {
                result.add(new RuleRendered());
                i++;
            } else {
                i++;
            }
        }
        return result;
    }

    private static String signature(List<Rendered> items) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                out.append('|');
            }
            out.append(items.get(i).signature());
        }
        return out.toString();
    }

    // ------------------------------------------------------------------
    // Markdown parsing
    // ------------------------------------------------------------------

    private sealed interface Block permits HeadingBlock, ParagraphBlock, CodeBlock, ListBlock, QuoteBlock, TableData,
            RuleBlock {
    }

    private record HeadingBlock(int level, String text) implements Block {
    }

    private record ParagraphBlock(String text) implements Block {
    }

    private record CodeBlock(String language, String code) implements Block {
    }

    private record ListItemData(String text, List<Block> children) {
    }

    private record ListBlock(boolean ordered, int start, List<ListItemData> items) implements Block {
    }

    private record QuoteBlock(List<Block> blocks) implements Block {
    }

    private record TableData(List<List<String>> rows, List<Boolean> headers) implements Block {
    }

    private record RuleBlock() implements Block {
    }

    private record Fence(char marker, int length, int indent, String language) {
    }

    private record ListMarker(int indent, boolean ordered, int start, int markerLength, String text) {
    }

    private static List<String> lines(String markdown) {
        String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ");
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < normalized.length(); i++) {
            if (normalized.charAt(i) == '\n') {
                lines.add(normalized.substring(start, i));
                start = i + 1;
            }
        }
        lines.add(normalized.substring(start));
        return lines;
    }

    private static List<Block> parseBlocks(List<String> lines) {
        List<Block> blocks = new ArrayList<>();
        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);
            if (line.isBlank()) {
                i++;
                continue;
            }
            Fence fence = fence(line);
            if (fence != null) {
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.size() && !closesFence(lines.get(i), fence)) {
                    if (code.length() > 0) {
                        code.append('\n');
                    }
                    code.append(stripSpaces(lines.get(i), fence.indent));
                    i++;
                }
                if (i < lines.size()) {
                    i++;
                }
                blocks.add(new CodeBlock(fence.language, code.toString()));
                continue;
            }
            if (leadingSpaces(line) >= 4) {
                StringBuilder code = new StringBuilder();
                while (i < lines.size()) {
                    String current = lines.get(i);
                    if (current.isBlank()) {
                        code.append('\n');
                        i++;
                        continue;
                    }
                    if (leadingSpaces(current) < 4) {
                        break;
                    }
                    code.append(current.substring(4)).append('\n');
                    i++;
                }
                String text = code.toString();
                while (text.endsWith("\n")) {
                    text = text.substring(0, text.length() - 1);
                }
                blocks.add(new CodeBlock(null, text));
                continue;
            }
            HeadingBlock heading = heading(line);
            if (heading != null) {
                blocks.add(heading);
                i++;
                continue;
            }
            if (isRule(line)) {
                blocks.add(new RuleBlock());
                i++;
                continue;
            }
            if (isQuote(line)) {
                List<String> inner = new ArrayList<>();
                while (i < lines.size()) {
                    String current = lines.get(i);
                    if (isQuote(current)) {
                        inner.add(stripQuote(current));
                        i++;
                    } else if (!current.isBlank() && !inner.isEmpty() && !startsBlock(lines, i)) {
                        inner.add(current);
                        i++;
                    } else {
                        break;
                    }
                }
                blocks.add(new QuoteBlock(parseBlocks(inner)));
                continue;
            }
            if (i + 1 < lines.size() && looksLikeTableRow(line) && isTableDelimiter(lines.get(i + 1))) {
                List<List<String>> rows = new ArrayList<>();
                List<Boolean> headers = new ArrayList<>();
                rows.add(splitTableRow(line));
                headers.add(true);
                i += 2;
                while (i < lines.size()) {
                    String current = lines.get(i);
                    if (current.isBlank() || !current.contains("|") || startsBlock(lines, i)) {
                        break;
                    }
                    rows.add(splitTableRow(current));
                    headers.add(false);
                    i++;
                }
                blocks.add(new TableData(rows, headers));
                continue;
            }
            ListMarker marker = listMarker(line);
            if (marker != null) {
                int[] next = {i};
                blocks.add(parseList(lines, next, marker.indent(), marker.ordered()));
                i = next[0];
                continue;
            }
            if (i + 1 < lines.size() && isSetextUnderline(lines.get(i + 1))) {
                int level = lines.get(i + 1).strip().charAt(0) == '=' ? 1 : 2;
                blocks.add(new HeadingBlock(level, line.strip()));
                i += 2;
                continue;
            }
            StringBuilder paragraph = new StringBuilder();
            int start = i;
            while (i < lines.size()) {
                String current = lines.get(i);
                if (current.isBlank()) {
                    break;
                }
                if (i > start && startsBlock(lines, i)) {
                    break;
                }
                if (paragraph.length() > 0) {
                    paragraph.append('\n');
                }
                paragraph.append(current.stripLeading());
                i++;
            }
            blocks.add(new ParagraphBlock(paragraph.toString()));
        }
        return blocks;
    }

    private static ListBlock parseList(List<String> lines, int[] index, int baseIndent, boolean ordered) {
        List<ListItemData> items = new ArrayList<>();
        int start = 1;
        ListMarker first = listMarker(lines.get(index[0]));
        if (first != null && first.start() > 0) {
            start = first.start();
        }
        while (index[0] < lines.size()) {
            ListMarker marker = listMarker(lines.get(index[0]));
            if (marker == null || marker.indent() != baseIndent || marker.ordered() != ordered) {
                break;
            }
            int contentIndent = baseIndent + marker.markerLength();
            List<String> inner = new ArrayList<>();
            inner.add(marker.text());
            index[0]++;
            while (index[0] < lines.size()) {
                String current = lines.get(index[0]);
                if (current.isBlank()) {
                    int j = index[0];
                    while (j < lines.size() && lines.get(j).isBlank()) {
                        j++;
                    }
                    if (j < lines.size() && leadingSpaces(lines.get(j)) > baseIndent) {
                        for (int k = index[0]; k < j; k++) {
                            inner.add("");
                        }
                        index[0] = j;
                        continue;
                    }
                    break;
                }
                int indent = leadingSpaces(current);
                if (indent <= baseIndent) {
                    break;
                }
                inner.add(stripSpaces(current, Math.min(contentIndent, indent)));
                index[0]++;
            }
            List<Block> children = parseBlocks(inner);
            String text = "";
            if (!children.isEmpty() && children.get(0) instanceof ParagraphBlock paragraph) {
                text = paragraph.text();
                children = new ArrayList<>(children.subList(1, children.size()));
            }
            items.add(new ListItemData(text, children));

            int j = index[0];
            while (j < lines.size() && lines.get(j).isBlank()) {
                j++;
            }
            if (j < lines.size()) {
                ListMarker next = listMarker(lines.get(j));
                if (next != null && next.indent() == baseIndent && next.ordered() == ordered) {
                    index[0] = j;
                    continue;
                }
            }
            break;
        }
        return new ListBlock(ordered, start, items);
    }

    private static boolean startsBlock(List<String> lines, int i) {
        String line = lines.get(i);
        if (line.isBlank()) {
            return true;
        }
        if (fence(line) != null || heading(line) != null || isRule(line) || isQuote(line) || listMarker(line) != null) {
            return true;
        }
        return i + 1 < lines.size() && line.contains("|") && isTableDelimiter(lines.get(i + 1));
    }

    private static Fence fence(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        if (i + 2 >= line.length()) {
            return null;
        }
        char c = line.charAt(i);
        if (c != '`' && c != '~') {
            return null;
        }
        int n = 0;
        while (i + n < line.length() && line.charAt(i + n) == c) {
            n++;
        }
        if (n < 3) {
            return null;
        }
        String info = line.substring(i + n).strip();
        if (c == '`' && info.contains("`")) {
            return null;
        }
        String language = info.isEmpty() ? null : info.split("\\s+")[0];
        return new Fence(c, n, i, language);
    }

    private static boolean closesFence(String line, Fence fence) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        int n = 0;
        while (i + n < line.length() && line.charAt(i + n) == fence.marker()) {
            n++;
        }
        return n >= fence.length() && line.substring(i + n).isBlank();
    }

    private static boolean isSetextUnderline(String line) {
        String text = line.strip();
        if (text.isEmpty()) {
            return false;
        }
        char c = text.charAt(0);
        if (c != '=' && c != '-') {
            return false;
        }
        for (int i = 1; i < text.length(); i++) {
            if (text.charAt(i) != c) {
                return false;
            }
        }
        return true;
    }

    private static HeadingBlock heading(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        int start = i;
        while (i < line.length() && line.charAt(i) == '#') {
            i++;
        }
        int level = i - start;
        if (level < 1 || level > 6) {
            return null;
        }
        if (i < line.length() && line.charAt(i) != ' ') {
            return null;
        }
        String text = line.substring(i).strip();
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '#') {
            end--;
        }
        if (end < text.length() && (end == 0 || text.charAt(end - 1) == ' ')) {
            text = text.substring(0, end).stripTrailing();
        }
        return new HeadingBlock(level, text);
    }

    private static boolean isRule(String line) {
        String text = line.strip();
        if (text.length() < 3) {
            return false;
        }
        char c = text.charAt(0);
        if (c != '-' && c != '*' && c != '_') {
            return false;
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            char x = text.charAt(i);
            if (x == c) {
                count++;
            } else if (x != ' ') {
                return false;
            }
        }
        return count >= 3;
    }

    private static boolean isQuote(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        return i < line.length() && line.charAt(i) == '>';
    }

    private static String stripQuote(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        String rest = line.substring(i + 1);
        return rest.startsWith(" ") ? rest.substring(1) : rest;
    }

    private static ListMarker listMarker(String line) {
        int indent = leadingSpaces(line);
        if (indent >= line.length()) {
            return null;
        }
        String text = line.substring(indent);
        char c = text.charAt(0);
        if (c == '-' || c == '*' || c == '+') {
            if (text.length() > 1 && Character.isWhitespace(text.charAt(1))) {
                String after = text.substring(1);
                String content = after.stripLeading();
                return new ListMarker(indent, false, 1, 1 + (after.length() - content.length()), content);
            }
            return null;
        }
        if (Character.isDigit(c)) {
            int i = 0;
            while (i < text.length() && i < 9 && Character.isDigit(text.charAt(i))) {
                i++;
            }
            if (i > 0 && i < text.length() && (text.charAt(i) == '.' || text.charAt(i) == ')')) {
                if (i + 1 < text.length() && Character.isWhitespace(text.charAt(i + 1))) {
                    int start = 1;
                    try {
                        start = Integer.parseInt(text.substring(0, i));
                    } catch (NumberFormatException e) {
                        // Keep the default start.
                    }
                    String after = text.substring(i + 1);
                    String content = after.stripLeading();
                    return new ListMarker(indent, true, start, i + 1 + (after.length() - content.length()), content);
                }
            }
        }
        return null;
    }

    private static boolean looksLikeTableRow(String line) {
        return line.contains("|");
    }

    private static boolean isTableDelimiter(String line) {
        if (!line.contains("-")) {
            return false;
        }
        List<String> cells = splitTableRow(line);
        if (cells.isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            String value = cell.strip();
            if (value.isEmpty()) {
                return false;
            }
            int start = value.startsWith(":") ? 1 : 0;
            int end = value.endsWith(":") ? value.length() - 1 : value.length();
            if (end - start < 1) {
                return false;
            }
            for (int i = start; i < end; i++) {
                if (value.charAt(i) != '-') {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<String> splitTableRow(String line) {
        String text = line.strip();
        if (text.startsWith("|")) {
            text = text.substring(1);
        }
        if (text.endsWith("|") && !text.endsWith("\\|")) {
            text = text.substring(0, text.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == '|') {
                cell.append('|');
                i++;
            } else if (c == '|') {
                cells.add(cell.toString().strip());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString().strip());
        return cells;
    }

    private static int leadingSpaces(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private static String stripSpaces(String line, int count) {
        int i = 0;
        while (i < line.length() && i < count && line.charAt(i) == ' ') {
            i++;
        }
        return line.substring(i);
    }

    // ------------------------------------------------------------------
    // Inline Markdown
    // ------------------------------------------------------------------

    private record InlineRun(String text, Style style, String link) {
    }

    private static List<InlineRun> inlineRuns(String text, Style style) {
        List<InlineRun> runs = new ArrayList<>();
        inline(text, 0, text.length(), style, runs);
        return runs;
    }

    private static void inline(String text, int start, int end, Style style, List<InlineRun> runs) {
        StringBuilder literal = new StringBuilder();
        int i = start;
        while (i < end) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < end && isPunctuation(text.charAt(i + 1))) {
                literal.append(text.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '\n') {
                flushLiteral(runs, literal, style);
                runs.add(new InlineRun("\n", style, style.link));
                i++;
                continue;
            }
            if (c == '`') {
                int n = 1;
                while (i + n < end && text.charAt(i + n) == '`') {
                    n++;
                }
                String ticks = "`".repeat(n);
                int close = findDelimiter(text, i + n, end, ticks);
                if (close >= 0) {
                    flushLiteral(runs, literal, style);
                    String code = text.substring(i + n, close);
                    if (code.length() >= 2 && code.startsWith(" ") && code.endsWith(" ") && !code.isBlank()) {
                        code = code.substring(1, code.length() - 1);
                    }
                    Style styled = style.copy();
                    styled.code = true;
                    runs.add(new InlineRun(code, styled, style.link));
                    i = close + n;
                    continue;
                }
            }
            if (c == '!' && i + 1 < end && text.charAt(i + 1) == '[') {
                int closeBracket = findUnescaped(text, i + 2, end, ']');
                if (closeBracket > 0 && closeBracket + 1 < end && text.charAt(closeBracket + 1) == '(') {
                    int closeParen = findUnescaped(text, closeBracket + 2, end, ')');
                    if (closeParen > 0) {
                        flushLiteral(runs, literal, style);
                        String alt = text.substring(i + 2, closeBracket).strip();
                        Style styled = style.copy();
                        styled.color = Theme.MUTED;
                        runs.add(new InlineRun(alt.isEmpty() ? "[画像]" : "[画像: " + plainInline(alt) + "]", styled, null));
                        i = closeParen + 1;
                        continue;
                    }
                }
            }
            if (c == '[') {
                int closeBracket = findUnescaped(text, i + 1, end, ']');
                if (closeBracket > 0 && closeBracket + 1 < end && text.charAt(closeBracket + 1) == '(') {
                    int closeParen = findUnescaped(text, closeBracket + 2, end, ')');
                    if (closeParen > 0) {
                        flushLiteral(runs, literal, style);
                        String label = text.substring(i + 1, closeBracket);
                        String url = text.substring(closeBracket + 2, closeParen).strip();
                        int space = url.indexOf(' ');
                        if (space > 0) {
                            url = url.substring(0, space);
                        }
                        Style styled = style.copy();
                        styled.link = url.isBlank() ? null : url;
                        inline(label, 0, label.length(), styled, runs);
                        i = closeParen + 1;
                        continue;
                    }
                }
            }
            if (c == '*' || c == '_' || c == '~') {
                boolean strike = c == '~';
                if (strike && (i + 1 >= end || text.charAt(i + 1) != '~')) {
                    literal.append(c);
                    i++;
                    continue;
                }
                int width = strike ? 2 : 1;
                if (!strike && i + 1 < end && text.charAt(i + 1) == c) {
                    width = 2;
                }
                if (strike && i + 2 < end && text.charAt(i + 2) == '~') {
                    literal.append(c);
                    i++;
                    continue;
                }
                String delimiter = String.valueOf(c).repeat(width);
                boolean canOpen = i + width < end && !Character.isWhitespace(text.charAt(i + width));
                int close = -1;
                if (canOpen) {
                    int from = i + width;
                    while (from < end) {
                        int found = findDelimiter(text, from, end, delimiter);
                        if (found < 0) {
                            break;
                        }
                        if (width == 1 && found + 1 < end && text.charAt(found + 1) == c) {
                            from = found + 2;
                            continue;
                        }
                        if (found > from && !Character.isWhitespace(text.charAt(found - 1))
                                && (c != '_' || found + width >= end || !isWordChar(text.charAt(found + width)))) {
                            close = found;
                            break;
                        }
                        from = found + width;
                    }
                }
                if (close > 0) {
                    flushLiteral(runs, literal, style);
                    Style styled = style.copy();
                    if (strike) {
                        styled.strike = true;
                    } else if (width == 2) {
                        styled.bold = true;
                        styled.color = MessageCard.TUI_ACCENT;
                    } else {
                        styled.italic = true;
                    }
                    inline(text, i + width, close, styled, runs);
                    i = close + width;
                    continue;
                }
            }
            if (c == '<') {
                int close = text.indexOf('>', i + 1);
                if (close > i + 1 && close < end) {
                    String inside = text.substring(i + 1, close);
                    if (inside.startsWith("http://") || inside.startsWith("https://")) {
                        flushLiteral(runs, literal, style);
                        Style styled = style.copy();
                        styled.link = inside;
                        runs.add(new InlineRun(inside, styled, inside));
                        i = close + 1;
                        continue;
                    }
                }
            }
            if (c == 'h' && (startsWithAt(text, i, end, "http://") || startsWithAt(text, i, end, "https://"))) {
                int j = i;
                while (j < end && !Character.isWhitespace(text.charAt(j)) && "<>()[]".indexOf(text.charAt(j)) < 0) {
                    j++;
                }
                int urlEnd = j;
                while (urlEnd > i && ".,;:!?".indexOf(text.charAt(urlEnd - 1)) >= 0) {
                    urlEnd--;
                }
                if (urlEnd - i > 8) {
                    flushLiteral(runs, literal, style);
                    String url = text.substring(i, urlEnd);
                    Style styled = style.copy();
                    styled.link = url;
                    runs.add(new InlineRun(url, styled, url));
                    i = urlEnd;
                    continue;
                }
            }
            literal.append(c);
            i++;
        }
        flushLiteral(runs, literal, style);
    }

    private static void flushLiteral(List<InlineRun> runs, StringBuilder literal, Style style) {
        if (literal.length() > 0) {
            runs.add(new InlineRun(literal.toString(), style, style.link));
            literal.setLength(0);
        }
    }

    private static String plainInline(String text) {
        StringBuilder out = new StringBuilder();
        for (InlineRun run : inlineRuns(text, new Style())) {
            out.append(run.text());
        }
        return out.toString();
    }

    private static boolean startsWithAt(String text, int index, int end, String prefix) {
        return index + prefix.length() <= end && text.startsWith(prefix, index);
    }

    private static int findDelimiter(String text, int from, int end, String delimiter) {
        for (int i = from; i + delimiter.length() <= end; i++) {
            if (text.startsWith(delimiter, i)) {
                return i;
            }
        }
        return -1;
    }

    private static int findUnescaped(String text, int from, int end, char target) {
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < end) {
                i++;
                continue;
            }
            if (c == target) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c);
    }

    private static boolean isPunctuation(char c) {
        return "\\`*_{}[]()#+-.!|>~<>".indexOf(c) >= 0;
    }

    // ------------------------------------------------------------------
    // Rendered segments
    // ------------------------------------------------------------------

    private abstract class Rendered {

        abstract String signature();

        abstract void build();

        abstract void update(Rendered fresh);

        abstract JComponent component();
    }

    private final class FlowRendered extends Rendered {

        private List<Block> blocks;

        private JTextPane pane;

        FlowRendered(List<Block> blocks) {
            this.blocks = blocks;
        }

        @Override
        String signature() {
            return "F";
        }

        @Override
        void build() {
            Flow flow = new Flow();
            renderBlocks(blocks, flow, new Style(), 0);
            flow.finish();
            pane = flow.pane();
        }

        @Override
        void update(Rendered fresh) {
            if (!(fresh instanceof FlowRendered next)) {
                return;
            }
            blocks = next.blocks;
            Flow flow = new Flow(pane);
            renderBlocks(blocks, flow, new Style(), 0);
            flow.finish();
            pane.revalidate();
            pane.repaint();
        }

        @Override
        JComponent component() {
            return pane;
        }
    }

    private final class CodeRendered extends Rendered {

        private String language;

        private String code;

        private JPanel box;

        private ARXLabel languageLabel;

        private JTextArea area;

        CodeRendered(String language, String code) {
            this.language = language;
            this.code = code;
        }

        @Override
        String signature() {
            return "C";
        }

        @Override
        void build() {
            Color background = Theme.mix(Theme.SURFACE, Theme.TEXT, 0.05);
            box = new JPanel(new MigLayout("insets 7 9 8 9, gap 4, wrap 1, fillx, hideMode 3"));
            box.setBackground(background);
            box.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));

            JPanel header = new JPanel(new MigLayout("insets 0, gap 6, fillx", "[grow,fill]4[]"));
            header.setOpaque(false);
            languageLabel = new ARXLabel();
            languageLabel.font(consoleFont(Font.BOLD, 10)).color(Theme.MUTED);
            header.add(languageLabel, "growx");

            area = new JTextArea();
            area.setEditable(false);
            area.setFont(consoleFont(Font.PLAIN, 12));
            area.setForeground(Theme.TEXT);
            area.setBackground(background);
            area.setCaretColor(Theme.TEXT);
            area.setBorder(BorderFactory.createEmptyBorder());
            area.setLineWrap(false);
            area.setColumns(28);

            ARXButton copy = new ARXButton("コピー", Icons.clipboard(12, Theme.MUTED),
                    ARXButton.Variant.SECONDARY, () -> {
                        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(area.getText()), null);
                    });
            copy.setToolTipText("コードをコピー");
            copy.setFont(Theme.font(Font.PLAIN, 10));
            header.add(copy);
            box.add(header, "growx");

            JScrollPane scroll = new JScrollPane(area);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
            scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
            box.add(scroll, "growx, wmin 0");
            applyCode();
        }

        private void applyCode() {
            languageLabel.setText(language == null || language.isBlank() ? "code" : language.strip());
            String text = code == null ? "" : code.stripTrailing();
            if (!area.getText().equals(text)) {
                area.setText(text);
            }
            int lines = Math.min(Math.max(area.getLineCount(), 1), 14);
            if (area.getRows() != lines) {
                area.setRows(lines);
            }
        }

        @Override
        void update(Rendered fresh) {
            if (!(fresh instanceof CodeRendered next)) {
                return;
            }
            language = next.language;
            code = next.code;
            applyCode();
            box.revalidate();
            box.repaint();
        }

        @Override
        JComponent component() {
            return box;
        }
    }

    private final class TableRendered extends Rendered {

        private final TableData table;

        private JComponent component;

        TableRendered(TableData table) {
            this.table = table;
        }

        @Override
        String signature() {
            return "T:" + table;
        }

        @Override
        void build() {
            component = renderTable(table);
        }

        @Override
        void update(Rendered fresh) {
            // A table only keeps this segment when its content is identical.
        }

        @Override
        JComponent component() {
            return component;
        }
    }

    private final class RuleRendered extends Rendered {

        private JSeparator separator;

        @Override
        String signature() {
            return "R";
        }

        @Override
        void build() {
            separator = new JSeparator();
            separator.setForeground(Theme.BORDER);
            separator.setBackground(Theme.BORDER);
            separator.setPreferredSize(new Dimension(10, 1));
        }

        @Override
        void update(Rendered fresh) {
        }

        @Override
        JComponent component() {
            return separator;
        }
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void renderBlocks(List<Block> blocks, Flow flow, Style style, int depth) {
        for (Block block : blocks) {
            renderTop(block, flow, style, depth);
        }
    }

    private void renderTop(Block block, Flow flow, Style style, int depth) {
        if (block instanceof HeadingBlock heading) {
            Style styled = style.copy();
            styled.size = switch (Math.max(1, Math.min(6, heading.level()))) {
            case 1 -> 16;
            case 2 -> 15;
            case 3 -> 14;
            case 4 -> 13;
            case 5 -> 13;
            default -> 12;
            };
            styled.bold = true;
            styled.color = MessageCard.TUI_ACCENT;
            int above = heading.level() <= 2 ? 12 : 10;
            renderParagraph(flow, heading.text(), styled,
                    paragraph(style.leftIndent, style.firstLineIndent, above, 3));
        } else if (block instanceof ParagraphBlock paragraph) {
            renderParagraph(flow, paragraph.text(), style,
                    paragraph(style.leftIndent, style.firstLineIndent, style.spaceAbove, 5));
        } else if (block instanceof ListBlock list) {
            renderList(list, flow, style, depth);
        } else if (block instanceof QuoteBlock quote) {
            Style styled = style.copy();
            styled.color = Theme.MUTED;
            styled.italic = true;
            styled.leftIndent += 14;
            renderQuote(quote.blocks(), flow, styled, depth + 1);
        } else if (block instanceof CodeBlock code) {
            Style styled = style.copy();
            styled.code = true;
            for (String line : code.code().split("\n", -1)) {
                flow.paragraph(paragraph(style.leftIndent, 0, 1, 1), () -> flow.append(line, flow.attrs(styled), null));
            }
        } else if (block instanceof TableData table) {
            for (List<String> row : table.rows()) {
                String text = String.join(" | ", row.stream().map(cell -> plainInline(cell).strip()).toList());
                flow.paragraph(paragraph(style.leftIndent, 0, 1, 1), () -> flow.append(text, flow.attrs(style), null));
            }
        }
    }

    private void renderQuote(List<Block> blocks, Flow flow, Style style, int depth) {
        for (Block block : blocks) {
            renderTop(block, flow, style, depth);
        }
    }

    private void renderParagraph(Flow flow, String text, Style style, SimpleAttributeSet paragraphAttributes) {
        List<InlineRun> runs = inlineRuns(text, style);
        flow.paragraph(paragraphAttributes, () -> {
            for (InlineRun run : runs) {
                flow.append(run.text(), flow.attrs(run.style()), run.link());
            }
        });
    }

    private void renderList(ListBlock list, Flow flow, Style style, int depth) {
        int index = list.start();
        int indent = 4 + depth * 18;
        for (ListItemData item : list.items()) {
            String marker = list.ordered() ? index++ + ". " : "- ";
            List<InlineRun> runs = inlineRuns(item.text() == null ? "" : item.text(), style);
            if (!item.text().isBlank() || item.children().isEmpty()) {
                // A negative first-line indent makes Swing paint the glyphs heavier, so the marker
                // shares the paragraph's left indent instead of hanging the text under it.
                flow.paragraph(paragraph(indent, 0, 2, 2), () -> {
                    flow.append(marker, flow.attrs(style), null);
                    for (InlineRun run : runs) {
                        flow.append(run.text(), flow.attrs(run.style()), run.link());
                    }
                });
            }
            for (Block child : item.children()) {
                if (child instanceof ListBlock nested) {
                    renderList(nested, flow, style, depth + 1);
                } else {
                    Style childStyle = style.copy();
                    childStyle.leftIndent = indent + 16;
                    childStyle.firstLineIndent = 0;
                    renderTop(child, flow, childStyle, depth + 1);
                }
            }
        }
    }

    private JComponent renderTable(TableData table) {
        List<List<String>> rows = table.rows();
        List<Boolean> headers = table.headers();
        if (rows.isEmpty()) {
            return new JPanel();
        }
        int columns = 1;
        for (List<String> row : rows) {
            columns = Math.max(columns, row.size());
        }
        MigLayout layout = new MigLayout("insets 0, gap 0, fillx, hideMode 3, wrap " + columns);
        layout.setColumnConstraints("[0,grow,fill]".repeat(columns));
        JPanel grid = new JPanel(layout);
        grid.setOpaque(false);
        grid.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        for (int r = 0; r < rows.size(); r++) {
            List<String> cells = rows.get(r);
            boolean header = r < headers.size() && headers.get(r);
            for (int c = 0; c < columns; c++) {
                String cell = c < cells.size() ? plainInline(cells.get(c)).strip() : "";
                ARXLabel label = new ARXLabel("<html><body style='width:150px'>"
                        + escapeHtml(cell).replace("\n", "<br>") + "</body></html>");
                label.setFont(header ? consoleFont(Font.BOLD, 12) : consoleFont(Font.PLAIN, 12));
                label.setForeground(Theme.TEXT);
                label.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, r + 1 < rows.size() ? 1 : 0, c + 1 < columns ? 1 : 0, Theme.BORDER),
                        BorderFactory.createEmptyBorder(5, 7, 5, 7)));
                grid.add(label, "growx, wmin 0");
            }
        }
        return grid;
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String monospaceFamily() {
        return TerminalFonts.font().getFamily();
    }

    private static Font consoleFont(int style, int size) {
        return new Font(monospaceFamily(), style, Theme.scale(size));
    }

    private static SimpleAttributeSet paragraph(int leftIndent, int firstLineIndent, int spaceAbove, int spaceBelow) {
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setLeftIndent(attrs, Theme.scale(leftIndent));
        StyleConstants.setFirstLineIndent(attrs, Theme.scale(firstLineIndent));
        StyleConstants.setSpaceAbove(attrs, Theme.scale(spaceAbove));
        StyleConstants.setSpaceBelow(attrs, Theme.scale(spaceBelow));
        StyleConstants.setLineSpacing(attrs, 0.18f);
        return attrs;
    }

    /** Text styles accumulated while walking inline Markdown. */
    private static final class Style {

        boolean bold;

        boolean italic;

        boolean strike;

        boolean code;

        int size = 13;

        Color color = Theme.TEXT;

        String link;

        int leftIndent;

        int firstLineIndent;

        int spaceAbove = 2;

        Style copy() {
            Style copy = new Style();
            copy.bold = bold;
            copy.italic = italic;
            copy.strike = strike;
            copy.code = code;
            copy.size = size;
            copy.color = color;
            copy.link = link;
            copy.leftIndent = leftIndent;
            copy.firstLineIndent = firstLineIndent;
            copy.spaceAbove = spaceAbove;
            return copy;
        }
    }

    /** Collects consecutive flow blocks into one selectable text pane. */
    private final class Flow {

        private JTextPane pane;

        private StyledDocument document;

        Flow() {
        }

        Flow(JTextPane existing) {
            pane = existing;
            document = existing.getStyledDocument();
            try {
                if (document.getLength() > 0) {
                    document.remove(0, document.getLength());
                }
            } catch (BadLocationException e) {
                // Empty document.
            }
        }

        private void ensure() {
            if (pane != null) {
                return;
            }
            JTextPane created = new JTextPane();
            created.setEditable(false);
            created.setOpaque(false);
            created.setBorder(null);
            created.setForeground(Theme.TEXT);
            created.setFont(consoleFont(Font.PLAIN, 13));
            created.setMinimumSize(new Dimension(0, 0));
            created.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    String url = linkAt(created, event);
                    if (url != null) {
                        openLink(url);
                    }
                }
            });
            created.addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent event) {
                    created.setCursor(Cursor.getPredefinedCursor(
                            linkAt(created, event) != null ? Cursor.HAND_CURSOR : Cursor.TEXT_CURSOR));
                }
            });
            pane = created;
            document = created.getStyledDocument();
        }

        private static String linkAt(JTextPane target, MouseEvent event) {
            int offset = target.viewToModel2D(event.getPoint());
            if (offset < 0) {
                return null;
            }
            AttributeSet attributes = target.getStyledDocument().getCharacterElement(offset).getAttributes();
            Object link = attributes.getAttribute(LINK_ATTRIBUTE);
            return link instanceof String value ? value : null;
        }

        void paragraph(SimpleAttributeSet paragraphAttributes, Runnable content) {
            ensure();
            int start = document.getLength();
            content.run();
            try {
                document.insertString(document.getLength(), "\n", attrs(new Style()));
                document.setParagraphAttributes(start, Math.max(1, document.getLength() - start),
                        paragraphAttributes, false);
            } catch (BadLocationException e) {
                // The document is only appended to on the event dispatch thread.
            }
        }

        void finish() {
            if (pane == null) {
                return;
            }
            try {
                int length = document.getLength();
                if (length > 0 && "\n".equals(document.getText(length - 1, 1))) {
                    document.remove(length - 1, 1);
                }
            } catch (BadLocationException e) {
                // Nothing to trim.
            }
        }

        JTextPane pane() {
            ensure();
            return pane;
        }

        void append(String text, SimpleAttributeSet attributes, String link) {
            if (text == null || text.isEmpty()) {
                return;
            }
            ensure();
            try {
                int start = document.getLength();
                if (link != null && !link.isBlank()) {
                    attributes.addAttribute(LINK_ATTRIBUTE, link);
                }
                document.insertString(start, text, attributes);
            } catch (BadLocationException e) {
                // Only appended on the event dispatch thread.
            }
        }

        SimpleAttributeSet attrs(Style style) {
            SimpleAttributeSet attrs = new SimpleAttributeSet();
            Font font = new Font(monospaceFamily(), style.bold ? Font.BOLD : Font.PLAIN, Theme.scale(style.size));
            StyleConstants.setFontFamily(attrs, font.getFamily());
            StyleConstants.setFontSize(attrs, font.getSize());
            StyleConstants.setBold(attrs, style.bold);
            StyleConstants.setItalic(attrs, style.italic);
            if (style.strike) {
                StyleConstants.setStrikeThrough(attrs, true);
            }
            if (style.link != null) {
                StyleConstants.setForeground(attrs, Theme.ACCENT);
                StyleConstants.setUnderline(attrs, true);
            } else {
                StyleConstants.setForeground(attrs, style.color == null ? Theme.TEXT : style.color);
            }
            if (style.code) {
                StyleConstants.setBackground(attrs, Theme.mix(Theme.SURFACE, Theme.TEXT, 0.08));
            }
            return attrs;
        }
    }

    private static void openLink(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")
                    || scheme.equalsIgnoreCase("mailto"))) {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(uri);
                }
            }
        } catch (Exception e) {
            // An invalid or unsupported URI is ignored.
        }
    }
}
