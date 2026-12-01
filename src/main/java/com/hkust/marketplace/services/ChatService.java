package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Private chat between a buyer and a listing's seller (Task 1.5, seller side in Task 2.5).
 * One thread per buyer per listing; the full history is kept and searchable. A buyer can send
 * a formal Make Offer in the chat, which is recorded as a request and shown in the thread.
 */
public final class ChatService {
    private final Services s;

    ChatService(Services s) { this.s = s; }

    /** A thread with what an inbox list needs to show. */
    public record ThreadSummary(ChatThread thread, String listingTitle, String otherName,
                                ChatMessage lastMessage, long unread) { }

    /** The buyer's thread about a listing, created if it does not exist yet. */
    public ChatThread openThread(Session buyer, String listingId) {
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Optional<ChatThread> existing = find(listingId, me.getUsername());
            if (existing.isPresent()) return existing.get();
            Listing l = s.store.listings().get(listingId);
            if (l == null || l.getStatus() == ListingStatus.DELETED || l.getStatus() == ListingStatus.REMOVED) {
                throw new ServiceException("This listing is no longer available.");
            }
            return create(l, me.getUsername());
        });
    }

    /** The thread linked to a request, opened by the seller from Manage Offers And Requests. */
    public ChatThread threadForRequest(Session seller, String requestId) {
        return s.store.write(() -> {
            Seller me = s.guard.requireSeller(seller);
            DealRequest r = s.store.requests().get(requestId);
            if (r == null) throw new ServiceException("This request no longer exists.");
            Listing l = s.guard.requireOwnListing(me, r.getListingId());
            return find(l.getId(), r.getBuyerUsername()).orElseGet(() -> create(l, r.getBuyerUsername()));
        });
    }

    private Optional<ChatThread> find(String listingId, String buyer) {
        return s.store.threads().values().stream()
                .filter(t -> t.getListingId().equals(listingId) && t.getBuyerUsername().equals(buyer)).findFirst();
    }

    private ChatThread create(Listing l, String buyer) {
        ChatThread t = new ChatThread(s.store.nextId("T"), l.getId(), buyer, l.getSellerUsername(), s.now());
        s.store.threads().put(t.getId(), t);
        return t;
    }

    /** The caller's threads (buyer or seller), most recent activity first. */
    public List<ThreadSummary> threads(Session session) {
        return s.store.read(() -> {
            User me = s.guard.require(session, UserRole.BUYER, UserRole.SELLER);
            return s.store.threads().values().stream()
                    .filter(t -> t.hasParticipant(me.getUsername()))
                    .map(t -> summary(t, me.getUsername()))
                    // A seller sees a thread once it has a message, or as soon as it is about one of
                    // the buyer's requests (e.g. opened from that request), even before anyone writes.
                    .filter(sum -> sum.lastMessage() != null || me.getRole() == UserRole.BUYER
                            || aboutARequest(sum.thread()))
                    .sorted(Comparator.comparing((ThreadSummary sum) -> sum.lastMessage() == null
                            ? sum.thread().getStartedAt() : sum.lastMessage().getSentAt()).reversed())
                    .toList();
        });
    }

    /** True if the thread's buyer has made a request (any status) on the thread's listing. */
    private boolean aboutARequest(ChatThread t) {
        return s.store.requests().values().stream()
                .anyMatch(r -> r.getListingId().equals(t.getListingId()) && r.getBuyerUsername().equals(t.getBuyerUsername()));
    }

    private ThreadSummary summary(ChatThread t, String me) {
        List<ChatMessage> msgs = messagesOf(t.getId());
        long unread = msgs.stream().filter(m -> !m.getSenderUsername().equals(me) && !m.isRead()).count();
        return new ThreadSummary(t, s.store.listings().get(t.getListingId()).getTitle(),
                s.users().displayName(t.otherParticipant(me)), msgs.isEmpty() ? null : msgs.get(msgs.size() - 1), unread);
    }

    public ThreadSummary summary(Session session, String threadId) {
        return s.store.read(() -> summary(participantThread(session, threadId), session.username()));
    }

    /** All messages of a thread in time order; the other participant's messages are marked read. */
    public List<ChatMessage> messages(Session session, String threadId) {
        return s.store.write(() -> {
            ChatThread t = participantThread(session, threadId);
            List<ChatMessage> msgs = messagesOf(t.getId());
            msgs.stream().filter(m -> !m.getSenderUsername().equals(session.username())).forEach(m -> m.setRead(true));
            return msgs;
        });
    }

    /** Why new messages cannot be sent in this thread, or empty if they can. */
    public Optional<String> closedReason(Session session, String threadId) {
        return s.store.read(() -> closedReason(participantThread(session, threadId), session.username()));
    }

    private Optional<String> closedReason(ChatThread t, String me) {
        Listing l = s.store.listings().get(t.getListingId());
        if (l.getStatus() == ListingStatus.DELETED || l.getStatus() == ListingStatus.REMOVED) {
            return Optional.of("This listing has been removed, so replies are closed. Earlier messages stay visible.");
        }
        User other = s.store.user(t.otherParticipant(me)).orElse(null);
        if (other == null || !other.isActive()) {
            return Optional.of("The other user's account is no longer active, so replies are closed.");
        }
        return Optional.empty();
    }

    /** Sends a free-text message and notifies the other participant. */
    public ChatMessage send(Session session, String threadId, String text) {
        List<String> errors = new ArrayList<>();
        String content = Validate.required(errors, text, "Message", AppConfig.MESSAGE_MAX);
        return s.store.write(() -> {
            ChatThread t = participantThread(session, threadId);
            Validate.throwIfAny(errors);
            closedReason(t, session.username()).ifPresent(r -> { throw new ServiceException(r); });
            return post(t, session.username(), content, null);
        });
    }

    /** Formal Make Offer in the chat (Sell listing): recorded as an offer and shown in the thread. */
    public ChatMessage sendOffer(Session buyer, String threadId, BigDecimal price, String message) {
        return s.store.write(() -> {
            ChatThread t = participantThread(buyer, threadId);
            Offer o = s.requests().submitOffer(buyer, t.getListingId(), price, message);
            return post(t, buyer.username(), "Offer: " + Format.money(o.getOfferPrice())
                    + (o.getMessage() == null ? "" : " — " + o.getMessage()), o.getId());
        });
    }

    /** Formal borrow request in the chat (Lend listing). */
    public ChatMessage sendBorrowRequest(Session buyer, String threadId, LocalDateTime start, LocalDateTime end,
                                         String message) {
        return s.store.write(() -> {
            ChatThread t = participantThread(buyer, threadId);
            BorrowRequest r = s.requests().submitBorrow(buyer, t.getListingId(), start, end, message);
            return post(t, buyer.username(), "Borrow request: " + Format.dateTimeSeconds(start) + " → "
                    + Format.dateTimeSeconds(end) + (r.getMessage() == null ? "" : " — " + r.getMessage()), r.getId());
        });
    }

    /** Messages containing the keyword in all of the caller's threads (threadId null) or one thread. */
    public List<ChatMessage> search(Session session, String threadId, String keyword) {
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        if (kw.isEmpty()) throw new ValidationException("Please enter a keyword to search for.");
        return s.store.read(() -> {
            User me = s.guard.require(session, UserRole.BUYER, UserRole.SELLER);
            Set<String> ids = new HashSet<>();
            if (threadId != null) ids.add(participantThread(session, threadId).getId());
            else s.store.threads().values().stream().filter(t -> t.hasParticipant(me.getUsername()))
                    .forEach(t -> ids.add(t.getId()));
            return s.store.messages().values().stream()
                    .filter(m -> ids.contains(m.getThreadId()) && m.getContent().toLowerCase(Locale.ROOT).contains(kw))
                    .sorted(Comparator.comparing(ChatMessage::getSentAt)).toList();
        });
    }

    private ChatThread participantThread(Session session, String threadId) {
        User me = s.guard.require(session, UserRole.BUYER, UserRole.SELLER);
        ChatThread t = s.store.threads().get(threadId);
        if (t == null) throw new ServiceException("This chat no longer exists.");
        if (!t.hasParticipant(me.getUsername())) throw new AccessDeniedException("You are not part of this chat.");
        return t;
    }

    private List<ChatMessage> messagesOf(String threadId) {
        return s.store.messages().values().stream().filter(m -> m.getThreadId().equals(threadId))
                .sorted(Comparator.comparing(ChatMessage::getSentAt)).toList();
    }

    private ChatMessage post(ChatThread t, String sender, String content, String requestId) {
        ChatMessage m = new ChatMessage(s.store.nextId("M"), t.getId(), sender, content, s.now(), requestId);
        s.store.messages().put(m.getId(), m);
        String recipient = t.otherParticipant(sender);
        String title = s.store.listings().get(t.getListingId()).getTitle();
        s.notifications().send(recipient, NotificationCategory.MESSAGE, "New message",
                s.users().displayName(sender) + " about \"" + title + "\": " + preview(content), RelatedType.THREAD, t.getId());
        return m;
    }

    private static String preview(String text) {
        return text.length() <= 60 ? text : text.substring(0, 57) + "...";
    }
}
