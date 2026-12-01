package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ChatService;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.utils.Format;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;

import java.util.List;
import java.util.Optional;

/**
 * One chat thread, shared by the buyer (Task 1.5) and the seller (Task 2.5):
 * full history in
 * time order (formal offers highlighted), search within the thread, and a reply
 * box that is
 * disabled when the chat is closed. A buyer can also send a formal Make Offer
 * from here.
 */
public final class ChatPanel extends VBox {
    private final Session session;
    private final String threadId;
    private final VBox messages = new VBox(8);
    private final ScrollPane scroller = new ScrollPane(messages);
    private final TextArea input = new TextArea();
    private final Button send = Ui.button("Send", "btn-primary");
    private Button offerButton;
    private final Label closed = Ui.muted("");
    private final TextField search = new TextField();
    private final Runnable afterChange;
    /**
     * Share of the chat's width a message bubble may take before its text wraps.
     */
    private static final double BUBBLE_SHARE = 0.7;

    /**
     * afterChange runs after a message or formal offer is sent (e.g. to refresh an
     * inbox list).
     */
    public ChatPanel(Session session, String threadId, Runnable afterChange) {
        super(10);
        this.session = session;
        this.threadId = threadId;
        this.afterChange = afterChange;
        getStyleClass().add("chat-panel");
        ChatService.ThreadSummary sum = Services.get().chat().summary(session, threadId);

        search.setPromptText("Search this chat…");
        search.setOnAction(e -> refresh());
        Button clear = Ui.button("Clear", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            search.clear();
            refresh();
        });
        HBox header = new HBox(10, Ui.title(sum.listingTitle()), Ui.muted("with " + sum.otherName()), Ui.hgrow(),
                search, clear);
        header.setAlignment(Pos.CENTER_LEFT);

        scroller.setFitToWidth(true);
        scroller.getStyleClass().add("chat-scroll");
        VBox.setVgrow(scroller, Priority.ALWAYS);

        input.setPromptText("Write a message… (Enter to send, Shift+Enter for a new line)");
        input.setPrefRowCount(2);
        input.setWrapText(true);
        input.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                e.consume();
                sendMessage();
            }
        });
        HBox.setHgrow(input, Priority.ALWAYS);
        send.setMinWidth(Region.USE_PREF_SIZE); // the message box shrinks in a narrow window, not the buttons
        send.setOnAction(e -> sendMessage());
        HBox compose = new HBox(8, input, send);
        compose.setAlignment(Pos.CENTER);
        if (session.role() == UserRole.BUYER) {
            formalOfferButton(sum.thread().getListingId()).ifPresent(b -> {
                offerButton = b;
                compose.getChildren().add(b);
            });
        }
        getChildren().addAll(header, scroller, closed, compose);
        refresh();
    }

    private Optional<Button> formalOfferButton(String listingId) {
        Listing l;
        try {
            l = Services.get().listings().get(session, listingId);
        } catch (ServiceException e) {
            return Optional.empty();
        }
        if (l.getListingType() == ListingType.GIVEAWAY)
            return Optional.empty();
        Button b = Ui.button(l.getListingType() == ListingType.SELL ? "Make Offer" : "Request Period", "btn-gold");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> {
            boolean sell = l.getListingType() == ListingType.SELL;
            boolean sent = sell
                    ? RequestDialogs.price("Make Offer", "Formal offer for \"" + l.getTitle() + "\" (asking "
                            + Format.money(l.getPrice()) + ")", l.getPrice(), "Send offer",
                            in -> Services.get().chat().sendOffer(session, threadId, in.price(), in.message()))
                    : RequestDialogs.period("Request To Borrow", "Borrowing period for \"" + l.getTitle()
                            + "\" (up to " + Format.duration(l.getLendingDuration()) + ")", l.getLendingDuration(),
                            "Send request",
                            in -> Services.get().chat().sendBorrowRequest(session, threadId, in.start(), in.end(),
                                    in.message()));
            if (sent) {
                Dialogs.info("Done", sell ? "Your offer was sent and added to My Deals."
                        : "Your borrow request was sent and added to My Deals.");
                refresh();
                afterChange.run();
            }
        });
        return Optional.of(b);
    }

    private void sendMessage() {
        if (input.getText().isBlank())
            return;
        if (Dialogs.attempt(() -> Services.get().chat().send(session, threadId, input.getText()), null)) {
            input.clear();
            refresh();
            afterChange.run();
        }
    }

    /** The thread this panel shows. */
    public String threadId() { return threadId; }

    /** Re-reads the messages; the reply being typed and the search box are kept. */
    public void refresh() {
        String kw = search.getText().trim();
        List<ChatMessage> msgs;
        try {
            msgs = kw.isEmpty() ? Services.get().chat().messages(session, threadId)
                    : Services.get().chat().search(session, threadId, kw);
        } catch (ServiceException e) {
            Dialogs.error(e.getMessage());
            return;
        }
        messages.getChildren().clear();
        if (msgs.isEmpty()) {
            messages.getChildren().add(Ui.muted(kw.isEmpty() ? "No messages yet — say hello!"
                    : "No message contains \"" + kw + "\"."));
        }
        for (ChatMessage m : msgs)
            messages.getChildren().add(bubble(m));
        Optional<String> reason = Services.get().chat().closedReason(session, threadId);
        closed.setText(reason.orElse(""));
        closed.setVisible(reason.isPresent());
        closed.setManaged(reason.isPresent());
        input.setDisable(reason.isPresent());
        send.setDisable(reason.isPresent());
        if (offerButton != null)
            offerButton.setDisable(reason.isPresent());
        Platform.runLater(() -> scroller.setVvalue(1.0));
    }

    private HBox bubble(ChatMessage m) {
        boolean mine = m.getSenderUsername().equals(session.username());
        Label text = new Label(m.getContent());
        text.setWrapText(true);
        // Long messages wrap at a share of the chat's width, whatever size the window
        // has.
        text.maxWidthProperty().bind(scroller.widthProperty().multiply(BUBBLE_SHARE));
        String who = mine ? "You" : Services.get().users().displayName(m.getSenderUsername());
        VBox box = new VBox(3, text, Ui.small(who + " · " + Format.dateTime(m.getSentAt())
                + (m.isFormalOffer() ? " · formal request" : "")));
        box.getStyleClass().addAll("chat-bubble", mine ? "chat-bubble-me" : "chat-bubble-other");
        if (m.isFormalOffer())
            box.getStyleClass().add("chat-offer");
        HBox row = new HBox(box);
        row.setAlignment(mine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }
}