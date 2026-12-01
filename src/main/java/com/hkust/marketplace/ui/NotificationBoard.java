package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Notification;
import com.hkust.marketplace.models.NotificationCategory;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Consumer;

/**
 * The notification board shared by all three portals (Tasks 1.8, 2.7, 3.6): newest first,
 * each with its category and timestamp, unread ones marked; filter by category; clicking a
 * notification marks it read and asks the portal to open the related item.
 */
public final class NotificationBoard extends VBox {
    private final Session session;
    private final Consumer<Notification> onOpen;
    private final ComboBox<NotificationCategory> filter =
            Ui.enumCombo(NotificationCategory.class, "Category", "All categories");
    private final VBox list = new VBox(10);

    public NotificationBoard(Session session, Consumer<Notification> onOpen) {
        super(14);
        this.session = session;
        this.onOpen = onOpen;
        filter.setMaxWidth(Region.USE_PREF_SIZE); // as wide as its longest category
        filter.valueProperty().addListener((o, a, b) -> refresh());
        Button markAll = Ui.button("Mark all as read", "btn-outline", "btn-sm");
        markAll.setOnAction(e -> {
            Dialogs.attempt(() -> Services.get().notifications().markAllRead(session), null); // a failed save is shown
            refresh();
        });
        HBox bar = new HBox(10, new Label("Show:"), filter, Ui.hgrow(), markAll);
        bar.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(bar, list);
        refresh();
    }

    public void refresh() {
        list.getChildren().clear();
        List<Notification> all = Services.get().notifications().list(session).stream()
                .filter(n -> filter.getValue() == null || n.getCategory() == filter.getValue()).toList();
        if (all.isEmpty()) {
            list.getChildren().add(new EmptyState("🔔", "No notifications",
                    filter.getValue() == null ? "You're all caught up." : "Nothing in this category."));
            return;
        }
        for (Notification n : all) list.getChildren().add(row(n));
    }

    private VBox row(Notification n) {
        Label title = Ui.bold((n.isRead() ? "" : "● ") + n.getTitle());
        if (!n.isRead()) title.getStyleClass().add("unread");
        HBox meta = new HBox(8, Badges.category(n.getCategory()), Ui.small(Format.dateTime(n.getCreatedAt())));
        meta.setAlignment(Pos.CENTER_LEFT);
        VBox item = new VBox(5, title, Ui.muted(n.getMessage()), meta);
        item.getStyleClass().addAll("notif-item", "clickable");
        if (!n.isRead()) item.getStyleClass().add("notif-unread");
        item.setOnMouseClicked(e -> {
            Dialogs.attempt(() -> Services.get().notifications().markRead(session, n.getId()), null);
            onOpen.accept(n);
            refresh();
        });
        return item;
    }
}
