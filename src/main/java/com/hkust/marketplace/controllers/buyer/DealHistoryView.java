package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.DealService.HistoryQuery;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * UC-B10 View Deal History (Task 1.9): the buyer's finished deals (completed, returned or
 * auto-returned), newest first, with the item, seller, deal date, deal type (Bought / Borrowed /
 * Received) and outcome. It is filtered by keyword, category, seller and a date range as the
 * buyer types; VIEW DEAL shows the deal with the rating the buyer gave, and a deal not rated yet
 * can be rated from here (UC-B11 at {Deal Selected}).
 */
final class DealHistoryView extends VBox {
    private final Session session;
    private final BuyerDashboardController shell;
    private final TextField keyword = Filters.search("Item title…", this::refresh);
    private final ComboBox<Category> category = Filters.choice(Category.class, "All categories", this::refresh);
    private final TextField seller = Filters.search("Seller…", this::refresh);
    private final DatePicker from = Filters.date("From date", this::refresh);
    private final DatePicker to = Filters.date("To date", this::refresh);
    private final Label error = Ui.errorLine();
    private final Label summary = Ui.muted("");
    private final TableView<Deal> table = new TableView<>();
    private final Button rate = Ui.button("Rate seller", "btn-gold", "btn-sm");
    /** A deal a notification points to: selected, scrolled to and opened once. */
    private String focusDealId;
    private boolean clearing;

    DealHistoryView(Session session, BuyerDashboardController shell) {
        super(12);
        this.session = session;
        this.shell = shell;
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> clear());
        Button details = Ui.button("View deal", "btn-primary", "btn-sm");
        Button listing = Ui.button("View listing", "btn-outline", "btn-sm");
        Button chat = Ui.button("💬 Chat", "btn-outline", "btn-sm");
        for (Button b : List.of(details, listing, chat)) {
            b.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        }
        details.setOnAction(e -> showDetails(selected()));
        listing.setOnAction(e -> shell.showListing(selected().getListingId()));
        chat.setOnAction(e -> shell.openChat(selected().getListingId()));
        rate.setOnAction(e -> rate(selected()));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateRateButton());
        buildTable();
        HBox foot = new HBox(10, summary, Ui.hgrow(), Ui.small("Double-click a deal for its details."),
                details, rate, listing, chat);
        foot.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Filters.bar(keyword, category, seller, from, to, clear), error, table, foot);
    }

    void focus(String dealId) {
        focusDealId = dealId;
    }

    private Deal selected() {
        return table.getSelectionModel().getSelectedItem();
    }

    private void clear() {
        clearing = true;
        try {
            keyword.clear();
            seller.clear();
            category.setValue(null);
            from.setValue(null);
            to.setValue(null);
        } finally {
            clearing = false;
        }
        refresh();
    }

    private void buildTable() {
        table.getStyleClass().add("admin-table");
        TableColumn<Deal, String> item = text("Item", d -> Services.get().deals().listingTitle(d));
        TableColumn<Deal, String> sellerCol = text("Seller", d -> Services.get().users().displayName(d.getSellerUsername()));
        TableColumn<Deal, LocalDateTime> date = new TableColumn<>("Deal date");
        date.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getCompletedDate()));
        date.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(LocalDateTime t, boolean empty) {
                super.updateItem(t, empty);
                setText(empty ? null : Format.dateTime(t));
            }
        });
        TableColumn<Deal, String> typeCol = text("Type", d -> d.getDealType().buyerLabel());
        TableColumn<Deal, DealStatus> outcome = new TableColumn<>("Outcome");
        outcome.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getStatus()));
        outcome.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(DealStatus s, boolean empty) {
                super.updateItem(s, empty);
                setGraphic(empty || s == null ? null : Badges.deal(s));
            }
        });
        TableColumn<Deal, String> price = text("Price", d -> d.getDealType() == DealType.PURCHASE
                ? Format.money(d.getAgreedPrice()) : d.getDealType() == DealType.GIVEAWAY ? "Free" : "—");
        TableColumn<Deal, String> rating = text("Your rating", d -> Services.get().reviews().forDeal(session, d.getId())
                .map(r -> Format.stars(r.getStars())).orElse("Not rated"));
        table.getColumns().setAll(List.of(item, sellerCol, date, typeCol, outcome, price, rating));
        table.setRowFactory(tv -> {
            TableRow<Deal> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) showDetails(row.getItem());
            });
            return row;
        });
    }

    private static TableColumn<Deal, String> text(String title, Function<Deal, String> value) {
        TableColumn<Deal, String> col = new TableColumn<>(title);
        col.setCellValueFactory(c -> new ReadOnlyStringWrapper(value.apply(c.getValue())));
        return col;
    }

    void refresh() {
        if (clearing) return;
        String selectedId = Optional.ofNullable(selected()).map(Deal::getId).orElse(focusDealId);
        List<Deal> deals;
        try {
            deals = Services.get().deals().history(session, new HistoryQuery(keyword.getText(), category.getValue(),
                    seller.getText(), from.getValue(), to.getValue()));
            Ui.showError(error, null);
        } catch (ValidationException e) { // A2: Invalid Date Range
            Ui.showError(error, e.getMessage());
            table.getItems().clear();
            summary.setText("");
            return;
        }
        boolean anyDeal = !Services.get().deals().history(session, HistoryQuery.all()).isEmpty();
        table.setPlaceholder(anyDeal
                ? new EmptyState("🔎", "No deal matches the criteria", "Change the filters or clear them.")    // A3
                : new EmptyState("📜", "There are no completed deals yet",                                     // A1
                "A deal appears here once it is completed or the item is returned."));
        table.getItems().setAll(deals);
        deals.stream().filter(d -> d.getId().equals(selectedId)).findFirst().ifPresent(d -> {
            table.getSelectionModel().select(d);
            table.scrollTo(d);
        });
        Fit.columns(table);
        updateRateButton();
        long unrated = deals.stream().filter(d -> Services.get().reviews().forDeal(session, d.getId()).isEmpty()).count();
        summary.setText(Format.plural(deals.size(), "deal") + (unrated > 0 ? " · " + unrated + " not rated yet" : ""));
        if (focusDealId != null) {
            String id = focusDealId;
            focusDealId = null; // opened once; later refreshes leave it alone
            deals.stream().filter(d -> d.getId().equals(id)).findFirst()
                    .ifPresent(d -> Platform.runLater(() -> showDetails(d)));
        }
    }

    private void updateRateButton() {
        Deal d = selected();
        rate.setDisable(d == null || Services.get().reviews().forDeal(session, d.getId()).isPresent());
    }

    // ---------------------------------------------------------------- VIEW DEAL and rating

    private void showDetails(Deal d) {
        if (d == null) return;
        Services svc = Services.get();
        Optional<Review> review = svc.reviews().forDeal(session, d.getId());
        ButtonType rateButton = new ButtonType("Rate seller", ButtonBar.ButtonData.OK_DONE);
        ButtonType[] actions = review.isPresent() ? new ButtonType[0] : new ButtonType[]{rateButton};
        Dialogs.details("Deal: " + svc.deals().listingTitle(d), details(d, review), actions)
                .filter(b -> b == rateButton).ifPresent(b -> rate(d));
    }

    private VBox details(Deal d, Optional<Review> review) {
        Services svc = Services.get();
        Facts facts = new Facts()
                .add("Item", svc.deals().listingTitle(d))
                .add("Seller", Format.person(svc.users().displayName(d.getSellerUsername()), d.getSellerUsername()))
                .add("Type", d.getDealType().buyerLabel())
                .add("Outcome", Badges.deal(d.getStatus()));
        switch (d.getDealType()) {
            case PURCHASE -> facts.add("Price paid", Format.money(d.getAgreedPrice()));
            case BORROW -> facts.add("Borrowing period", Format.dateTimeSeconds(d.getStartDate()) + " → "
                    + Format.dateTimeSeconds(d.getDueDate()) + " (" + Format.duration(Duration.between(d.getStartDate(),
                    d.getDueDate())) + ")");
            case GIVEAWAY -> facts.add("Price", "Free (giveaway)");
        }
        facts.add("Started", Format.dateTimeSeconds(d.getStartDate()))
                .add(switch (d.getStatus()) {
                    case RETURNED -> "Returned";
                    case AUTO_RETURNED -> "Returned automatically";
                    default -> "Completed";
                }, Format.dateTimeSeconds(d.getCompletedDate()));
        VBox box = new VBox(14, facts, Ui.title("Your rating"));
        box.getChildren().add(review.map(RateSellerDialog::rating)
                .orElseGet(() -> Ui.muted("You have not rated this deal yet.")));
        return box;
    }

    private void rate(Deal d) {
        if (d == null) return;
        String seller = Services.get().users().displayName(d.getSellerUsername());
        RateSellerDialog.rate(session, d, "Rate " + seller + " for \"" + Services.get().deals().listingTitle(d) + "\"");
        shell.refresh();
    }
}
