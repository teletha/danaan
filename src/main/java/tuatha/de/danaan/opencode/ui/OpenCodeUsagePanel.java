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
import java.awt.Dimension;
import java.awt.Font;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;

import com.formdev.flatlaf.FlatClientProperties;

import laevatain.component.ARXLabel;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.UsageLimits;
import tuatha.de.danaan.opencode.UsageLimits.Budget;
import tuatha.de.danaan.opencode.UsageLimits.Meter;

/** Compact OpenCode Go and Console budget usage display for the activity sidebar. */
final class OpenCodeUsagePanel extends JPanel {

    private static final DateTimeFormatter RESET_FORMAT = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final ARXLabel workspace = new ARXLabel();

    private final JPanel meters = new JPanel(new MigLayout("insets 0, gap 5, wrap 1, fillx, hideMode 3"));

    private final JPanel budgets = new JPanel(new MigLayout("insets 0, gap 5, wrap 1, fillx, hideMode 3"));

    private final ARXLabel status = new ARXLabel("使用状況を取得中…");

    OpenCodeUsagePanel() {
        super(new MigLayout("insets 8 10, gap 4, wrap 1, fillx, hideMode 3"));
        setOpaque(true);
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(1, 2, 1, 2)));

        ARXLabel title = new ARXLabel("API 使用状況");
        title.font(Theme.font(Font.BOLD, 11)).color(Theme.TEXT);
        add(title, "growx");

        workspace.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        workspace.setVisible(false);
        add(workspace, "growx, wmin 0");

        meters.setOpaque(false);
        meters.setVisible(false);
        add(meters, "growx, wmin 0");

        budgets.setOpaque(false);
        budgets.setVisible(false);
        add(budgets, "growx, wmin 0");

        status.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        add(status, "growx, wmin 0");
    }

    void setLoading() {
        if (meters.getComponentCount() == 0 && budgets.getComponentCount() == 0) {
            status.setText("使用状況を取得中…");
            status.setVisible(true);
        }
    }

    void setLimits(UsageLimits limits) {
        meters.removeAll();
        budgets.removeAll();
        if (limits == null) {
            workspace.setVisible(false);
            meters.setVisible(false);
            budgets.setVisible(false);
            status.setText("サインインしていないか、使用状況がありません");
            status.setVisible(true);
            revalidate();
            repaint();
            return;
        }
        UsageLimits.Workspace info = limits.workspace();
        if (info != null && info.name() != null && !info.name().isBlank()) {
            workspace.setText("ワークスペース: " + info.name());
            workspace.setToolTipText(info.usageURL());
            workspace.setVisible(true);
        } else {
            workspace.setVisible(false);
        }
        boolean hasMeters = false;
        if (limits.go() != null) {
            hasMeters |= addMeter("5時間", limits.go().rolling());
            hasMeters |= addMeter("週間", limits.go().weekly());
            hasMeters |= addMeter("月間", limits.go().monthly());
        }
        meters.setVisible(hasMeters);

        List<Budget> list = limits.budgets();
        int shown = 0;
        for (Budget budget : list) {
            if (shown >= 4) {
                break;
            }
            budgets.add(budgetRow(budget), "growx, wmin 0");
            shown++;
        }
        budgets.setVisible(shown > 0);
        status.setVisible(!hasMeters && shown == 0);
        if (!hasMeters && shown == 0) {
            status.setText("利用可能な使用状況がありません");
        }
        revalidate();
        repaint();
    }

    void setError(String message) {
        if (meters.getComponentCount() == 0 && budgets.getComponentCount() == 0) {
            String text = message == null || message.isBlank() ? "使用状況を取得できません" : "使用状況を取得できません: " + message;
            status.setText(text);
            status.setToolTipText(text);
            status.setVisible(true);
        }
    }

    private boolean addMeter(String label, Meter meter) {
        if (meter == null) {
            return false;
        }
        double percent = Math.max(0, meter.percent());
        String percentText = formatPercent(percent);
        Color color = colorFor(percent, meter.limited());
        JPanel row = new JPanel(new MigLayout("insets 0, fillx", "[]6[grow,fill]6[]6[]"));
        row.setOpaque(false);

        ARXLabel name = new ARXLabel(label);
        name.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        name.setPreferredSize(new Dimension(meterLabelWidth(name.getFont()), name.getPreferredSize().height));
        name.setHorizontalAlignment(SwingConstants.LEFT);
        ARXLabel reset = new ARXLabel(resetText(meter.resetsAt()));
        reset.font(Theme.font(Font.PLAIN, 10)).color(Theme.MUTED);
        reset.setPreferredSize(new Dimension(resetLabelWidth(reset.getFont()), reset.getPreferredSize().height));
        reset.setHorizontalAlignment(SwingConstants.RIGHT);
        reset.setToolTipText(fullResetText(meter.resetsAt()));

        JProgressBar bar = progressBar(percent, color);
        ARXLabel percentLabel = new ARXLabel(percentText);
        percentLabel.font(Theme.font(Font.BOLD, 11)).color(color);
        percentLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        // Reserve room for a three-digit percentage so 100% never widens the row.
        int percentWidth = percentLabel.getFontMetrics(percentLabel.getFont()).stringWidth("100.0%") + 4;
        percentLabel.setPreferredSize(new Dimension(percentWidth, percentLabel.getPreferredSize().height));

        row.add(name, "shrinkx 0");
        row.add(bar, "growx, wmin 30");
        row.add(percentLabel, "shrinkx 0");
        row.add(reset, "shrinkx 0");
        meters.add(row, "growx, wmin 0");
        return true;
    }

    private JPanel budgetRow(Budget budget) {
        double limit = budget.limit();
        double spent = budget.spent();
        double percent = limit > 0 ? Math.max(0, Math.min(100, spent * 100 / limit)) : 0;
        Color color = colorFor(percent, false);
        JPanel row = new JPanel(new MigLayout("insets 0, fillx", "[]6[grow,fill]6[]6[]"));
        row.setOpaque(false);

        String label = "Console 予算";
        if (budget.per() != null && !budget.per().isBlank()) {
            label += " (" + budget.per() + ")";
        }
        ARXLabel name = new ARXLabel(label);
        name.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        ARXLabel reset = new ARXLabel(resetText(budget.resetsAt()));
        reset.font(Theme.font(Font.PLAIN, 10)).color(Theme.MUTED);
        reset.setPreferredSize(new Dimension(resetLabelWidth(reset.getFont()), reset.getPreferredSize().height));
        reset.setHorizontalAlignment(SwingConstants.RIGHT);
        reset.setToolTipText(fullResetText(budget.resetsAt()));

        JProgressBar bar = progressBar(percent, color);
        ARXLabel amount = new ARXLabel("$" + money(spent) + " / $" + money(limit));
        amount.font(Theme.font(Font.BOLD, 11)).color(color);

        row.add(name, "shrinkx 0");
        row.add(bar, "growx, wmin 30");
        row.add(amount, "shrinkx 0");
        row.add(reset, "shrinkx 0");
        StringBuilder tip = new StringBuilder(label);
        if (budget.scope() != null) {
            tip.append(" · ").append(budget.scope());
        }
        if (budget.coverage() != null) {
            tip.append(" · ").append(budget.coverage());
        }
        if (!budget.vendors().isEmpty()) {
            tip.append(" · vendors: ").append(String.join(", ", budget.vendors()));
        }
        if (!budget.models().isEmpty()) {
            tip.append(" · models: ").append(String.join(", ", budget.models().stream().map(m -> m.name() == null ? m.modelID() : m.name()).toList()));
        }
        row.setToolTipText(tip.toString());
        return row;
    }

    /** Keeps every meter's label column the same width so the bars start at the same place. */
    private static int meterLabelWidth(Font font) {
        ARXLabel probe = new ARXLabel();
        probe.setFont(font);
        var metrics = probe.getFontMetrics(font);
        int width = 0;
        for (String label : List.of("5時間", "週間", "月間")) {
            width = Math.max(width, metrics.stringWidth(label));
        }
        return width + 2;
    }

    /** Reserves one date column width so every reset time ends at the same right edge. */
    private static int resetLabelWidth(Font font) {
        ARXLabel probe = new ARXLabel();
        probe.setFont(font);
        var metrics = probe.getFontMetrics(font);
        return Math.max(metrics.stringWidth("88/88 88:88"), metrics.stringWidth("まもなく")) + 2;
    }

    private static JProgressBar progressBar(double percent, Color color) {
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setValue((int) Math.round(Math.max(0, Math.min(100, percent))));
        bar.setStringPainted(false);
        bar.setBorderPainted(false);
        bar.setForeground(color);
        bar.setBackground(Theme.HOVER);
        bar.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
        bar.setPreferredSize(new Dimension(0, 5));
        return bar;
    }

    private static Color colorFor(double percent, boolean limited) {
        if (limited || percent >= 90) {
            return Theme.DANGER;
        }
        if (percent >= 70) {
            return Theme.GOLD;
        }
        return Theme.ACCENT;
    }

    private static String formatPercent(double percent) {
        long rounded = Math.round(percent);
        if (Math.abs(percent - rounded) < 0.05) {
            return rounded + "%";
        }
        return String.format(Locale.ROOT, "%.1f%%", percent);
    }

    private static String money(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String resetText(long resetsAt) {
        if (resetsAt <= 0) {
            return "";
        }
        long remaining = resetsAt - System.currentTimeMillis();
        if (remaining <= 0) {
            return "まもなく";
        }
        return RESET_FORMAT.format(Instant.ofEpochMilli(resetsAt).atZone(ZoneId.systemDefault()));
    }

    private static String fullResetText(long resetsAt) {
        if (resetsAt <= 0) {
            return null;
        }
        return "リセット: " + RESET_FORMAT.format(Instant.ofEpochMilli(resetsAt).atZone(ZoneId.systemDefault()));
    }
}
