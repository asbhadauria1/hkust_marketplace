package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.DealService;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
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
 * UC-A05 View All Deals (Task 3.5): the record of every deal (sold, lent and given) across the
 * system, newest first, with the item title, buyer and seller usernames, deal type, start date,
 * return or completion date and status. It can be filtered by keyword, type, status, buyer,
 * seller and a date range (applied to the start date), and sorted by any column; VIEW DEAL shows
 * the listing, the agreed price or borrowing period, the request and any rating.
 */
final class AllDealsView extends VBox {
    private final Session session;
    private final TextField keyword = Filters.search("Item title…", this::refresh);
    private final ComboBox<DealType> type = Filters.choice(DealType.class, "All types", this::refresh);
    private final ComboBox<DealStatus> status = Filters.choice(DealStatus.class, "All statuses", this::refresh);
    private final TextField buyer = Filters.search("Buyer…", this::refresh);
    private final TextField seller = Filters.search("Seller…", this::refresh);
    private final DatePicker from = Filters.date("Started from", this::refresh);
    private final DatePicker to = Filters.date("Started until", this::refresh);
    private final Label error = Ui.errorLine();
    private final Label summary = Ui.muted("");
    private final TableView<Deal> table = new TableView<>();

    AllDealsView(Session session) {
        super(12);
        this.session = session;
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            for (TextField f : List.of(keyword, buyer, seller)) f.clear();
            type.setValue(null);
            status.setValue(null);
            from.setValue(null);
            to.setValue(null);
        });
        Button details = Ui.button("View deal details", "btn-primary", "btn-sm");
        details.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        details.setOnAction(e -> showDetails(table.getSelectionModel().getSelectedItem()));
        buildTable();
        HBox foot = new HBox(10, summary, Ui.hgrow(), Ui.small("Double-click a deal for its details."), details);
        foot.setAlignment(Pos.CENTER_LEFT);
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(Filters.bar(keyword, type, status, buyer, seller, from, to, clear), error, table, foot);
    }

    private void buildTable() {
        table.getStyleClass().add("admin-table");
        // Columns are sized to their content by Fit.columns after every refresh, which also
        // picks the resize policy: extra width shared out, or sideways scrolling in a narrow window.
        TableColumn<Deal, String> item = text("Item", d -> Services.get().deals().listingTitle(d));
        TableColumn<Deal, String> buyerCol = text("Buyer", d -> "@" + d.getBuyerUsername());
        TableColumn<Deal, String> sellerCol = text("Seller", d -> "@" + d.getSellerUsername());
        TableColumn<Deal, String> typeCol = text("Type", d -> d.getDealType().sellerLabel());
        TableColumn<Deal, LocalDateTime> start = date("Start date", Deal::getStartDate, d -> "");
        TableColumn<Deal, LocalDateTime> end = date("Return / complete date", Deal::getCompletedDate,
                d -> d.getStatus() == DealStatus.IN_PROGRESS && d.getDueDate() != null
                        ? "due " + Format.dateTimeSeconds(d.getDueDate()) : "—");
        TableColumn<Deal, DealStatus> statusCol = new TableColumn<>("Status");
        statusCol.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getStatus()));
        statusCol.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(DealStatus s, boolean empty) {
                super.updateItem(s, empty);
                setGraphic(empty || s == null ? null : Badges.deal(s));
            }
        });
        table.getColumns().setAll(List.of(item, buyerCol, sellerCol, typeCol, start, end, statusCol));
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

    /** A date column that sorts by the date itself; {@code ifMissing} is shown when the date is not set. */
    private static TableColumn<Deal, LocalDateTime> date(String title, Function<Deal, LocalDateTime> value,
                                                         Function<Deal, String> ifMissing) {
        TableColumn<Deal, LocalDateTime> col = new TableColumn<>(title);
        col.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(value.apply(c.getValue())));
        col.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(LocalDateTime t, boolean empty) {
                super.updateItem(t, empty);
                if (empty) {
                    setText(null);
                } else if (t != null) {
                    setText(Format.dateTime(t));
                } else {
                    Deal d = getTableRow() == null ? null : getTableRow().getItem();
                    setText(d == null ? "—" : ifMissing.apply(d));
                }
            }
        });
        return col;
    }

    void refresh() {
        String selected = Optional.ofNullable(table.getSelectionModel().getSelectedItem()).map(Deal::getId).orElse(null);
        List<Deal> deals;
        try {
            deals = Services.get().deals().search(session, new DealService.DealQuery(keyword.getText(), type.getValue(),
                    status.getValue(), buyer.getText(), seller.getText(), from.getValue(), to.getValue()));
            Ui.showError(error, null);
        } catch (ValidationException e) { // UC-A05 A2: Invalid Date Range
            Ui.showError(error, e.getMessage());
            table.getItems().clear();
            summary.setText("");
            return;
        }
        boolean anyDeal = !Services.get().deals().all(session).isEmpty();
        table.setPlaceholder(anyDeal
                ? new EmptyState("🔎", "No deals match the criteria", "Change the filters or clear them.")
                : new EmptyState("🤝", "There are no deals yet", "A deal is made when a seller accepts a request."));
        table.getItems().setAll(deals);
        deals.stream().filter(d -> d.getId().equals(selected)).findFirst().ifPresent(d -> table.getSelectionModel().select(d));
        Fit.columns(table);
        long inProgress = deals.stream().filter(d -> d.getStatus() == DealStatus.IN_PROGRESS).count();
        long finished = deals.stream().filter(d -> d.getStatus().isFinished()).count();
        summary.setText(deals.size() + " deal(s) · " + inProgress + " in progress · " + finished + " finished · "
                + (deals.size() - inProgress - finished) + " cancelled");
    }

    // ---------------------------------------------------------------- VIEW DEAL

    private void showDetails(Deal d) {
        if (d == null) return;
        Dialogs.attempt(() -> details(d)).ifPresent(box -> Dialogs.details("Deal details", box));
    }

    /** The deal's full details: parties, agreed price or borrowing period, dates, listing, request and rating. */
    private VBox details(Deal d) {
        Services svc = Services.get();
        Listing l = svc.listings().get(session, d.getListingId());
        Facts facts = new Facts()
                .add("Deal", d.getId() + " · " + d.getDealType().sellerLabel())
                .add("Status", Badges.deal(d.getStatus()))
                .add("Buyer", Format.person(svc.users().displayName(d.getBuyerUsername()), d.getBuyerUsername()))
                .add("Seller", Format.person(svc.users().displayName(d.getSellerUsername()), d.getSellerUsername()));
        switch (d.getDealType()) {
            case PURCHASE -> facts.add("Agreed price", Format.money(d.getAgreedPrice()));
            case BORROW -> facts.add("Borrowing period", Format.dateTimeSeconds(d.getStartDate()) + " → "
                    + Format.dateTimeSeconds(d.getDueDate()) + " (" + Format.duration(Duration.between(d.getStartDate(),
                    d.getDueDate())) + ")");
            case GIVEAWAY -> facts.add("Price", "Free (giveaway)");
        }
        facts.add("Start date", Format.dateTimeSeconds(d.getStartDate()));
        if (d.getDueDate() != null) facts.add("Due date", Format.dateTimeSeconds(d.getDueDate()));
        facts.add(d.getDealType() == DealType.BORROW ? "Returned" : "Completed", Format.dateTimeSeconds(d.getCompletedDate()));

        HBox listingRow = new HBox(12, new PhotoView(l.getThumbnail().map(Photo::getImageFile).orElse(null), PhotoView.Size.THUMB),
                new VBox(4, Ui.bold(l.getTitle()), Ui.muted(l.getListingType().label() + " · " + l.getCategory().label()
                        + " · " + l.getCondition().label() + " · " + Format.terms(l)), Badges.listing(l.getStatus())));
        listingRow.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(14, facts, Ui.title("Listing"), listingRow);

        DealRequest r0 = svc.requests().get(session, d.getRequestId());
        box.getChildren().addAll(Ui.title("Request"),
                Ui.muted(r0.getKind() + " sent " + Format.dateTime(r0.getCreatedAt()) + " · " + ListingModeration.requestTerms(r0)),
                Ui.muted(r0.getMessage() == null ? "No message from the buyer." : "Buyer's message: “" + r0.getMessage() + "”"));

        box.getChildren().add(Ui.title("Rating"));
        Optional<Review> review = svc.reviews().forDeal(session, d.getId());
        if (review.isEmpty()) {
            box.getChildren().add(Ui.muted(d.getStatus().isFinished() ? "The buyer has not rated this deal yet."
                    : "The buyer can rate the seller once the deal is finished."));
        } else {
            Review r = review.get();
            HBox head = new HBox(10, Ui.stars(r.getStars()), Ui.small(Format.dateTime(r.getCreatedAt())), Ui.hgrow());
            head.setAlignment(Pos.CENTER_LEFT);
            if (r.isFlagged()) head.getChildren().add(Badges.of("Flagged", "pending"));
            if (r.isHidden()) head.getChildren().add(Badges.of("Hidden", "rejected"));
            box.getChildren().addAll(head, Ui.muted("“" + r.getComment() + "”"));
            if (r.getSellerReply() != null) box.getChildren().add(Ui.muted("↳ Seller's reply: " + r.getSellerReply()));
        }
        return box;
    }
}
