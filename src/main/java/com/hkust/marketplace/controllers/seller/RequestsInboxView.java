package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ChatService;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.List;

/**
 * UC-S04 Manage Offers And Requests (Task 2.5) — the seller's Offer / Request Management screen
 * and chat Inbox. Requests tab: accept, decline, counter (offers and borrow requests) and open
 * the linked chat. Chats tab: every thread with unread counts, a search across all chats, and
 * the shared ChatPanel.
 */
final class RequestsInboxView extends VBox {
    private final Session session;
    private final SellerDashboardController nav;
    private final TabPane tabs = new TabPane();
    private final Tab requestsTab = new Tab("Requests");
    private final Tab chatsTab = new Tab("Chats");
    private final CheckBox openOnly = new CheckBox("Show only open requests");
    private final VBox requestList = new VBox(12);
    private final VBox threadList = new VBox(8);
    private final StackPane chatArea = new StackPane();
    private final TextField chatSearch = Fit.searchField("Search all chats…");
    /** Share of the Chats tab the thread list first takes; the seller can drag the divider. */
    private static final double THREAD_LIST_SHARE = 0.3;
    private String selectedThread;
    /** The chat shown, kept across refreshes so that a reply being typed survives them. */
    private ChatPanel openChat;
    private String highlightRequest;

    RequestsInboxView(Session session, SellerDashboardController nav, String threadId, String requestId) {
        super(10);
        this.session = session;
        this.nav = nav;
        this.selectedThread = threadId;
        this.highlightRequest = requestId;
        VBox.setVgrow(tabs, Priority.ALWAYS);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        openOnly.setSelected(requestId == null);
        openOnly.selectedProperty().addListener((o, a, b) -> renderRequests());
        VBox reqPage = new VBox(12, openOnly, Ui.scroll(requestList));
        reqPage.setStyle("-fx-padding: 12 0 0 0;");
        requestsTab.setContent(reqPage);

        chatSearch.setOnAction(e -> renderThreads());
        Button clear = Ui.button("Clear", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            chatSearch.clear();
            renderThreads();
        });
        HBox searchBar = new HBox(6, chatSearch, clear);
        HBox.setHgrow(chatSearch, Priority.ALWAYS);
        ScrollPane threadScroll = Ui.scroll(threadList);
        VBox.setVgrow(threadScroll, Priority.ALWAYS);
        VBox left = new VBox(8, searchBar, threadScroll);
        left.setMinWidth(Region.USE_PREF_SIZE); // never narrower than its search bar
        SplitPane chatPage = new SplitPane(left, chatArea);
        chatPage.getStyleClass().add("chat-split");
        chatPage.setDividerPositions(THREAD_LIST_SHARE);
        SplitPane.setResizableWithParent(left, false); // a wider window gives the room to the chat
        chatsTab.setContent(chatPage);

        tabs.getTabs().addAll(requestsTab, chatsTab);
        if (threadId != null) tabs.getSelectionModel().select(chatsTab);
        getChildren().add(tabs);
    }

    void refresh() {
        renderRequests();
        renderThreads();
    }

    // ================================================================ requests

    private void renderRequests() {
        requestList.getChildren().clear();
        List<DealRequest> requests = Services.get().requests().forSeller(session, openOnly.isSelected());
        if (requests.isEmpty()) {
            requestList.getChildren().add(new EmptyState("📨", openOnly.isSelected() ? "No open requests" : "No requests yet",
                    "Offers, borrow requests and claims on your listings will appear here."));
        }
        requests.forEach(r -> requestList.getChildren().add(requestCard(r)));
        long open = Services.get().requests().forSeller(session, true).size();
        requestsTab.setText("Requests" + (open > 0 ? " (" + open + ")" : ""));
    }

    private VBox requestCard(DealRequest r) {
        Listing l = Services.get().listings().get(session, r.getListingId());
        String buyer = Services.get().users().displayName(r.getBuyerUsername());
        HBox head = new HBox(10, Ui.bold(r.getKind() + " · " + l.getTitle()), Ui.hgrow(), Badges.request(r.getStatus()));
        head.setAlignment(Pos.CENTER_LEFT);
        VBox card = Ui.card(6, head, Ui.muted("From " + buyer + " (@" + r.getBuyerUsername() + ") · "
                + Format.dateTime(r.getCreatedAt())));
        if (r.getId().equals(highlightRequest)) card.setStyle("-fx-border-color: #A68137; -fx-border-width: 2; -fx-border-radius: 12;");

        if (r instanceof Offer o) {
            card.getChildren().add(Ui.bold("Offered " + Format.money(o.getOfferPrice()) + "  (asking " + Format.money(l.getPrice()) + ")"));
            if (o.getCounterPrice() != null) card.getChildren().add(Ui.muted("Your counter-offer: " + Format.money(o.getCounterPrice())));
        } else if (r instanceof BorrowRequest b) {
            card.getChildren().add(Ui.bold("Borrow " + Format.dateTimeSeconds(b.getProposedStart()) + " → "
                    + Format.dateTimeSeconds(b.getProposedEnd()) + "  ("
                    + Format.duration(java.time.Duration.between(b.getProposedStart(), b.getProposedEnd())) + ")"));
            if (b.getCounterStart() != null) card.getChildren().add(Ui.muted("Your counter-offer: "
                    + Format.dateTimeSeconds(b.getCounterStart()) + " → " + Format.dateTimeSeconds(b.getCounterEnd())));
        } else {
            card.getChildren().add(Ui.bold("Wants to claim this giveaway"));
        }
        if (r.getMessage() != null) card.getChildren().add(Ui.muted("“" + r.getMessage() + "”"));
        if (r.getStatus() == RequestStatus.COUNTERED) card.getChildren().add(Ui.small("Waiting for the buyer to accept or decline your counter-offer."));

        HBox actions = new HBox(8);
        if (r.getStatus() == RequestStatus.PENDING) {
            Button accept = Ui.button("Accept", "btn-success", "btn-sm");
            accept.setOnAction(e -> accept(r, l, buyer));
            Button decline = Ui.button("Decline", "btn-danger", "btn-sm");
            decline.setOnAction(e -> {
                if (Dialogs.confirm("Decline " + r.getKind().toLowerCase(), "Decline " + buyer + "'s "
                        + r.getKind().toLowerCase() + " for \"" + l.getTitle() + "\"?", "Decline")) {
                    Dialogs.attempt(() -> Services.get().requests().decline(session, r.getId()), null);
                    nav.refresh();
                }
            });
            actions.getChildren().addAll(accept, decline);
            if (!(r instanceof Claim)) {
                Button counter = Ui.button("Counter", "btn-outline", "btn-sm");
                counter.setOnAction(e -> counter(r, l));
                actions.getChildren().add(counter);
            }
        }
        Button chat = Ui.button("💬 Chat", "btn-outline", "btn-sm");
        chat.setOnAction(e -> Dialogs.attempt(() -> Services.get().chat().threadForRequest(session, r.getId()))
                .ifPresent(t -> openThread(t.getId())));
        actions.getChildren().add(chat);
        card.getChildren().add(actions);
        return card;
    }

    private void accept(DealRequest r, Listing l, String buyer) {
        long others = Services.get().requests().forSeller(session, true).stream()
                .filter(x -> x.getListingId().equals(l.getId()) && !x.getId().equals(r.getId())).count();
        String result = switch (l.getListingType()) {
            case SELL -> "The listing will be Reserved for " + buyer + ".";
            case LEND -> "The listing will be Lent to " + buyer + ".";
            case GIVEAWAY -> "The item will be Reserved for " + buyer + ".";
        };
        String warn = others > 0 ? "\n\nThe other " + others + " open request(s) on this listing will be declined." : "";
        if (Dialogs.confirm("Accept " + r.getKind().toLowerCase(), result + warn, "Accept")) {
            Dialogs.attempt(() -> Services.get().requests().accept(session, r.getId()),
                    "Accepted. " + buyer + " has been notified and can follow the deal in My Deals.");
            nav.refresh();
        }
    }

    private void counter(DealRequest r, Listing l) {
        boolean sent = false;
        if (r instanceof Offer o) {
            sent = RequestDialogs.price("Counter-offer", "Propose a different price for \"" + l.getTitle()
                            + "\" (buyer offered " + Format.money(o.getOfferPrice()) + ")", l.getPrice(), "Send counter-offer",
                    in -> Services.get().requests().counterOffer(session, r.getId(), in.price(), in.message()));
        } else if (r instanceof BorrowRequest) {
            sent = RequestDialogs.period("Counter-offer", "Propose a different borrowing period for \"" + l.getTitle()
                            + "\" (up to " + Format.duration(l.getLendingDuration()) + ")", l.getLendingDuration(), "Send counter-offer",
                    in -> Services.get().requests().counterBorrow(session, r.getId(), in.start(), in.end(), in.message()));
        }
        if (sent) Dialogs.info("Done", "Counter-offer sent to the buyer.");
        nav.refresh(); // also when it was refused: the request may have changed meanwhile
    }

    // ================================================================ chats

    private void openThread(String threadId) {
        selectedThread = threadId;
        tabs.getSelectionModel().select(chatsTab);
        renderThreads();
    }

    private void renderThreads() {
        // Open the selected thread first: reading it marks its messages read, so the list counts are current.
        if (selectedThread != null) {
            try {
                if (openChat != null && openChat.threadId().equals(selectedThread)) {
                    openChat.refresh();
                } else {
                    openChat = new ChatPanel(session, selectedThread, this::renderThreads);
                }
                if (chatArea.getChildren().size() != 1 || chatArea.getChildren().get(0) != openChat) {
                    chatArea.getChildren().setAll(openChat);
                }
            } catch (ServiceException e) {
                selectedThread = null;
                openChat = null;
            }
        }
        if (selectedThread == null) {
            chatArea.getChildren().setAll(new EmptyState("💬", "Select a chat", "Choose a conversation on the left."));
        }
        threadList.getChildren().clear();
        String kw = chatSearch.getText().trim();
        if (!kw.isEmpty()) {
            renderSearch(kw);
        } else {
            List<ChatService.ThreadSummary> threads = Services.get().chat().threads(session);
            if (threads.isEmpty()) threadList.getChildren().add(Ui.muted("No chats yet."));
            for (ChatService.ThreadSummary t : threads) threadList.getChildren().add(threadItem(t));
            long unread = threads.stream().mapToLong(ChatService.ThreadSummary::unread).sum();
            chatsTab.setText("Chats" + (unread > 0 ? " (" + unread + ")" : ""));
        }
    }

    private VBox threadItem(ChatService.ThreadSummary t) {
        // One line, cut with "…" at whatever width the list has.
        Label preview = Ui.muted(t.lastMessage() == null ? "No messages yet"
                : t.lastMessage().getContent().replace('\n', ' '));
        preview.setWrapText(false);
        preview.setMinWidth(0);
        HBox top = new HBox(6, Ui.bold(t.otherName()), Ui.hgrow());
        if (t.unread() > 0) {
            Label count = new Label(String.valueOf(t.unread()));
            count.getStyleClass().add("sidebar-count");
            top.getChildren().add(count);
        }
        VBox item = new VBox(3, top, Ui.small(t.listingTitle()), preview);
        item.getStyleClass().add("thread-item");
        if (t.thread().getId().equals(selectedThread)) item.getStyleClass().add("thread-selected");
        item.setOnMouseClicked(e -> {
            selectedThread = t.thread().getId();
            nav.refresh(); // re-renders this view and the sidebar's unread counts
        });
        return item;
    }

    private void renderSearch(String kw) {
        List<ChatMessage> hits;
        try {
            hits = Services.get().chat().search(session, null, kw);
        } catch (ServiceException e) {
            threadList.getChildren().add(Ui.muted(e.getMessage()));
            return;
        }
        threadList.getChildren().add(Ui.small(hits.size() + " message(s) contain \"" + kw + "\""));
        if (hits.isEmpty()) threadList.getChildren().add(Ui.muted("No message matches the keyword."));
        for (ChatMessage m : hits) {
            ChatService.ThreadSummary t = Services.get().chat().summary(session, m.getThreadId());
            VBox item = new VBox(3, Ui.bold(t.otherName() + " · " + t.listingTitle()), Ui.muted(m.getContent()),
                    Ui.small(Format.dateTime(m.getSentAt())));
            item.getStyleClass().add("thread-item");
            item.setOnMouseClicked(e -> {
                chatSearch.clear();
                openThread(m.getThreadId());
            });
            threadList.getChildren().add(item);
        }
    }
}
