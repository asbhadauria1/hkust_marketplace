package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Labelled;
import com.hkust.marketplace.utils.Format;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Small helpers so every screen builds labels, sections and pickers the same way. */
public final class Ui {
    private Ui() { }

    public static Label title(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("section-title");
        return l;
    }

    public static Label bold(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("text-strong");
        l.setWrapText(true);
        return l;
    }

    public static Label muted(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("text-muted");
        l.setWrapText(true);
        return l;
    }

    /**
     * Explanatory text that wraps to the width its container gets from its other content,
     * instead of widening the container to the length of the text.
     */
    public static Label note(String text) {
        Label l = muted(text);
        l.setMinWidth(0);
        l.setPrefWidth(0);
        l.setMaxWidth(Double.MAX_VALUE);
        return l;
    }

    public static Label small(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("text-small");
        l.setWrapText(true);
        return l;
    }

    /** "★★★★☆" for a 1–5 rating, in the rating colour. */
    public static Label stars(int n) {
        Label l = new Label(Format.stars(n));
        l.getStyleClass().add("stars");
        return l;
    }

    /** A hidden red message line; {@link #showError} shows or hides it. */
    public static Label errorLine() {
        Label l = new Label();
        l.getStyleClass().add("form-errors");
        l.setWrapText(true);
        l.setMaxWidth(Double.MAX_VALUE);
        showError(l, null);
        return l;
    }

    /** Shows {@code message} on an error line, or hides the line when it is null. */
    public static void showError(Label line, String message) {
        line.setText(message == null ? "" : message);
        line.setVisible(message != null);
        line.setManaged(message != null);
    }

    /**
     * Outlines {@code node}, the item a notification points to, and (the first time the screen
     * shows it) scrolls it into view. Later refreshes keep the outline but leave the scroll alone.
     */
    public static void focus(Node node, boolean scroll) {
        node.getStyleClass().add("card-focus");
        if (scroll) Platform.runLater(() -> scrollIntoView(node));
    }

    private static void scrollIntoView(Node node) {
        ScrollPane sp = null;
        for (Parent p = node.getParent(); p != null && sp == null; p = p.getParent()) {
            if (p instanceof ScrollPane s) sp = s;
        }
        if (sp == null || sp.getContent() == null || node.getScene() == null) return;
        node.getScene().getRoot().applyCss();
        node.getScene().getRoot().layout();
        Node content = sp.getContent();
        Bounds b = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
        double gap = node.getParent() instanceof VBox v ? v.getSpacing() : 0; // keep the list's own gap above it
        double hidden = content.getBoundsInLocal().getHeight() - sp.getViewportBounds().getHeight();
        if (hidden > 0) sp.setVvalue(Math.max(0, Math.min(1, (b.getMinY() - gap) / hidden)));
    }

    /** A labelled form field: caption above the control. */
    public static VBox field(String caption, Node control) {
        Label c = new Label(caption);
        c.getStyleClass().add("field-label");
        VBox box = new VBox(5, c, control);
        if (control instanceof Region r) r.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    /**
     * The amount typed in a price box, or empty if it is blank or not a number (a lone "." can be
     * typed on the way to "0.5", so the boxes allow it, but it is not an amount).
     */
    public static Optional<BigDecimal> amount(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return Optional.empty();
        try {
            return Optional.of(new BigDecimal(t));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public static VBox card(double spacing, Node... children) {
        VBox box = new VBox(spacing, children);
        box.getStyleClass().add("card");
        return box;
    }

    /** A vertical scroll pane that fits its content to the width. */
    public static ScrollPane scroll(Node content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("page-scroll");
        return sp;
    }

    public static Region hgrow() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Button button(String text, String... styles) {
        Button b = new Button(text);
        b.getStyleClass().addAll(styles);
        return b;
    }

    public static VBox page(Node... children) {
        VBox v = new VBox(16, children);
        v.setPadding(new Insets(4));
        return v;
    }

    /** Combo box over an enum's values showing their labels; optional "any" entry shown as null. */
    public static <E extends Enum<E> & Labelled> ComboBox<E> enumCombo(Class<E> type, String prompt, String anyLabel) {
        ComboBox<E> combo = new ComboBox<>();
        if (anyLabel != null) combo.getItems().add(null);
        combo.getItems().addAll(type.getEnumConstants());
        combo.setPromptText(prompt);
        combo.setConverter(labelConverter(anyLabel));
        combo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(E item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item == null ? (anyLabel != null ? anyLabel : prompt) : item.label());
            }
        });
        combo.setMaxWidth(Double.MAX_VALUE);
        return combo;
    }

    public static <E extends Labelled> StringConverter<E> labelConverter(String nullLabel) {
        return new StringConverter<>() {
            @Override public String toString(E e) { return e == null ? (nullLabel == null ? "" : nullLabel) : e.label(); }
            @Override public E fromString(String s) { return null; }
        };
    }

    /** Multi-select checklist over enum values (e.g. preferred meet-up locations). */
    public static <E extends Enum<E> & Labelled> CheckListView<E> checkList(Class<E> type, List<E> selected) {
        return new CheckListView<>(List.of(type.getEnumConstants()), selected);
    }

    /** Simple checkbox list (JavaFX has none built in). */
    public static final class CheckListView<E extends Labelled> extends FlowPane {
        private final List<CheckBox> boxes;
        private final List<E> items;

        /** How many check boxes the list prefers per row; it wraps to fewer when given less room. */
        private static final int COLUMNS = 3;

        CheckListView(List<E> items, List<E> selected) {
            super(14, 8);
            this.items = items;
            this.boxes = items.stream().map(i -> {
                CheckBox cb = new CheckBox(i.label());
                cb.setSelected(selected != null && selected.contains(i));
                return cb;
            }).toList();
            getChildren().addAll(boxes);
        }

        /** Preferred width: COLUMNS of the widest check box, measured with its real font. */
        @Override protected double computePrefWidth(double height) {
            double widest = boxes.stream().mapToDouble(b -> b.prefWidth(-1)).max().orElse(0);
            int columns = Math.min(COLUMNS, boxes.size());
            return snappedLeftInset() + columns * widest + Math.max(0, columns - 1) * getHgap() + snappedRightInset();
        }

        @Override protected double computePrefHeight(double width) {
            return super.computePrefHeight(width >= 0 ? width : computePrefWidth(-1));
        }

        public List<E> getSelected() {
            return java.util.stream.IntStream.range(0, items.size()).filter(i -> boxes.get(i).isSelected())
                    .mapToObj(items::get).toList();
        }
    }

    public static <T> ComboBox<T> combo(List<T> items, String prompt) {
        ComboBox<T> c = new ComboBox<>(FXCollections.observableArrayList(items));
        c.setPromptText(prompt);
        c.setMaxWidth(Double.MAX_VALUE);
        return c;
    }
}
