/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import java.awt.Component;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import kiss.I;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggleButton;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** The ARX-styled prompt used to name one or more new folders or files in the file manager. */
final class NewItemDialog {

    /** What the dialog creates. */
    enum Kind {
        FOLDER("フォルダ"), FILE("ファイル");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** How many paths the dialog accepts. */
    enum Mode {
        SINGLE("単一"), MULTIPLE("複数");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** Creates the requested paths and reports the first failure, if any. */
    interface Creator {
        void create(Kind kind, List<Path> targets, Consumer<Exception> completed);
    }

    private final ARXDialog dialog;

    private final ARXTextField name = new ARXTextField(24);

    private final ARXTextArea batch = new ARXTextArea(6, 28);

    private final ARXScrollPane batchScroll;

    private final ARXToggleButton<Kind> kindToggle = new ARXToggleButton<>(Kind.values());

    private final ARXToggleButton<Mode> modeToggle = new ARXToggleButton<>(Mode.values());

    private final ARXLabel nameLabel = new ARXLabel();

    private final ARXLabel destination = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final ARXLabel hint = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final ARXLabel summary = new ARXLabel(" ").font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final ARXLabel error = new ARXLabel(" ");

    private final JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));

    private final Path parent;

    private final Function<Kind, String> initialNames;

    private final Function<String, String> validate;

    private final Creator creator;

    private Kind kind;

    private String initialName;

    private boolean submitted;

    private boolean creating;

    /**
     * @param owner the component whose window hosts the overlay
     * @param parent the directory the items are created in
     * @param kind whether to start with folders or empty files
     * @param initialNames supplies the suggested name for each kind
     * @param validate returns a problem message for one path segment, or null when it is valid
     * @param creator creates all target paths and reports completion
     */
    static void show(Component owner, Path parent, Kind kind, Function<Kind, String> initialNames,
            Function<String, String> validate, Creator creator) {
        new NewItemDialog(owner, parent, kind, initialNames, validate, creator).open();
    }

    private NewItemDialog(Component owner, Path parent, Kind kind, Function<Kind, String> initialNames,
            Function<String, String> validate, Creator creator) {
        this.parent = parent;
        this.kind = kind;
        this.initialNames = initialNames;
        this.validate = validate;
        this.creator = creator;
        this.initialName = initialNames.apply(kind);

        name.setText(initialName);
        batch.setText(initialName);
        batchScroll = new ARXScrollPane(batch);
        batchScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        batchScroll.setVisible(false);

        kindToggle.setSelectedItem(kind);
        kindToggle.onSelected(this::setKind);
        modeToggle.setSelectedIndex(0);
        modeToggle.onSelected(mode -> applyMode());

        DocumentListener changes = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                updateInput();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                updateInput();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                updateInput();
            }
        };
        name.getDocument().addDocumentListener(changes);
        batch.getDocument().addDocumentListener(changes);

        destination.setText("作成先: " + compact(parent));
        destination.setToolTipText(parent.toString());
        error.setForeground(Theme.DANGER);
        hint.setText("Enterで作成");

        JPanel nameHeader = new JPanel(new MigLayout("insets 0, fillx", "[grow,fill][][]"));
        nameHeader.setOpaque(false);
        nameHeader.add(nameLabel, "gapright 8");
        nameHeader.add(kindToggle, "gapright 8");
        nameHeader.add(modeToggle);
        updateKindText();

        content.setOpaque(false);
        content.add(destination, "growx, wmin 0, gapbottom 2");
        content.add(nameHeader, "growx");
        content.add(name, "hmin 34, hidemode 3");
        content.add(batchScroll, "hmin 140, hidemode 3");
        content.add(hint, "growx, wmin 0, gapbottom -2");
        content.add(summary, "growx, wmin 0, gapbottom -2");
        content.add(error, "growx, wmin 0, hmin 18");

        dialog = new ARXDialog(owner, content).title(I.translate(kind == Kind.FILE ? "New file" : "New folder").get())
                .size(520, -1)
                .confirmIf(I.translate("Create").get(), Icons.check(16, null), this::submit);
        name.addActionListener(event -> dialog.acceptConfirmation());
        batch.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "create");
        batch.getActionMap().put("create", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dialog.acceptConfirmation();
            }
        });
        updateInput();
    }

    private void open() {
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            dialog.relayout();
            name.requestFocusInWindow();
            name.selectAll();
        });
    }

    private void setKind(Kind next) {
        if (next == null || next == kind) {
            return;
        }
        String previous = initialName;
        kind = next;
        initialName = initialNames.apply(next);
        if (name.getText().isBlank() || name.getText().equals(previous)) {
            name.setText(initialName);
        }
        if (batch.getText().isBlank() || batch.getText().equals(previous)) {
            batch.setText(initialName);
        }
        if (kindToggle.getSelectedItem() != kind) {
            kindToggle.setSelectedItem(kind);
        }
        updateKindText();
        applyMode();
    }

    private void updateKindText() {
        nameLabel.setText(I.translate(kind == Kind.FILE ? "File name" : "Folder name"));
        if (dialog != null) {
            dialog.title(I.translate(kind == Kind.FILE ? "New file" : "New folder").get());
        }
    }

    private void applyMode() {
        boolean multiple = multiple();
        name.setVisible(!multiple);
        batchScroll.setVisible(multiple);
        hint.setText(multiple
                ? kind == Kind.FILE
                        ? "1行に1つ。 / で階層を指定。Ctrl+Enterで作成"
                        : "1行に1つ。 / で階層を作成。Ctrl+Enterで作成"
                : "Enterで作成");
        content.revalidate();
        dialog.relayout();
        SwingUtilities.invokeLater(this::focusInput);
        updateInput();
    }

    private void updateInput() {
        if (creating) {
            return;
        }
        String text = inputText();
        if (text.isBlank()) {
            error.setText(" ");
            summary.setText(" ");
            return;
        }
        String problem = syntaxProblem();
        error.setText(problem == null ? " " : problem);
        long count = multiple()
                ? text.lines().map(String::strip).filter(line -> !line.isEmpty()).count()
                : 1;
        summary.setText(multiple() && count > 0 ? "入力: " + count + " 件" : " ");
    }

    private boolean submit() {
        if (submitted || creating) {
            return false;
        }
        if (inputText().isBlank()) {
            error.setText(kind == Kind.FILE ? "ファイル名を入力してください。" : "フォルダ名を入力してください。");
            focusInput();
            return false;
        }
        List<Path> targets;
        try {
            targets = parseTargets();
        } catch (IllegalArgumentException problem) {
            error.setText(problem.getMessage());
            focusInput();
            return false;
        }
        Set<Path> newDirectories = new LinkedHashSet<>();
        String problem = existenceProblem(targets, newDirectories);
        if (problem != null) {
            error.setText(problem);
            focusInput();
            return false;
        }
        if (newDirectories.isEmpty() && kind == Kind.FOLDER) {
            error.setText("作成するフォルダがありません。");
            focusInput();
            return false;
        }
        creating = true;
        setInputsEnabled(false);
        summary.setText("作成中...");
        try {
            creator.create(kind, targets, failure -> {
                creating = false;
                setInputsEnabled(true);
                if (failure == null) {
                    submitted = true;
                    dialog.close();
                } else {
                    summary.setText(" ");
                    error.setText("作成できませんでした: "
                            + (failure.getMessage() == null ? "不明なエラー" : failure.getMessage()));
                    focusInput();
                }
            });
        } catch (RuntimeException failure) {
            creating = false;
            setInputsEnabled(true);
            summary.setText(" ");
            error.setText("作成できませんでした: " + failure.getMessage());
        }
        return false;
    }

    private String existenceProblem(List<Path> targets, Set<Path> newDirectories) {
        boolean multiple = multiple();
        for (Path target : targets) {
            Path current = parent;
            for (Path segment : parent.relativize(target)) {
                current = current.resolve(segment);
                if (Files.exists(current)) {
                    if (!Files.isDirectory(current)) {
                        return "同名のファイルがあります: " + current.getFileName();
                    }
                } else {
                    newDirectories.add(current);
                }
            }
            if (!multiple && Files.exists(target) && kind == Kind.FOLDER) {
                return "同名の項目が既に存在します。";
            }
            if (kind == Kind.FILE && Files.exists(target)) {
                return "同名の項目が既に存在します。";
            }
        }
        return null;
    }

    private List<Path> parseTargets() {
        boolean multiple = multiple();
        List<Path> targets = new ArrayList<>();
        List<String> lines = List.of(inputText().split("\\R", -1));
        int lineNumber = 0;
        for (String raw : lines) {
            lineNumber++;
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.matches("^[A-Za-z]:.*") || line.startsWith("/") || line.startsWith("\\")) {
                throw problem(multiple, lineNumber, "絶対パスは指定できません。");
            }
            String normalized = line.replace('\\', '/');
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            if (normalized.isEmpty()) {
                throw problem(multiple, lineNumber, "フォルダ名を入力してください。");
            }
            Path target = parent;
            for (String segment : normalized.split("/", -1)) {
                if (segment.isEmpty()) {
                    throw problem(multiple, lineNumber, "空の階層名があります。");
                }
                String segmentProblem = validate.apply(segment);
                if (segmentProblem != null) {
                    throw problem(multiple, lineNumber, segmentProblem);
                }
                target = target.resolve(segment);
            }
            targets.add(target.normalize());
        }
        if (targets.isEmpty()) {
            throw problem(multiple, 0, kind == Kind.FILE ? "ファイル名を入力してください。" : "フォルダ名を入力してください。");
        }
        return List.copyOf(new LinkedHashSet<>(targets));
    }

    private static IllegalArgumentException problem(boolean multiple, int line, String message) {
        return new IllegalArgumentException(multiple && line > 0 ? line + "行目: " + message : message);
    }

    private boolean multiple() {
        return modeToggle.getSelectedItem() == Mode.MULTIPLE;
    }

    private String inputText() {
        return multiple() ? batch.getText() : name.getText();
    }

    private String syntaxProblem() {
        try {
            parseTargets();
            return null;
        } catch (IllegalArgumentException problem) {
            return problem.getMessage();
        }
    }

    private void setInputsEnabled(boolean enabled) {
        name.setEnabled(enabled);
        batch.setEnabled(enabled);
        kindToggle.setEnabled(enabled);
        modeToggle.setEnabled(enabled);
    }

    private void focusInput() {
        if (multiple()) {
            batch.requestFocusInWindow();
        } else {
            name.requestFocusInWindow();
        }
    }

    private static String compact(Path path) {
        String value = path.toString();
        return value.length() <= 64 ? value : "…" + value.substring(value.length() - 63);
    }
}
