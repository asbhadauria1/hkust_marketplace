package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;

import java.util.Comparator;
import java.util.List;

/**
 * Notification boards for all three portals (Tasks 1.8, 2.7, 3.6). Other services create
 * notifications through the package-private {@code send} methods, inside their own write.
 */
public final class NotificationService {
    private final Services s;

    NotificationService(Services s) { this.s = s; }

    /** The caller's notifications, newest first. */
    public List<Notification> list(Session session) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            return s.store.notifications().values().stream()
                    .filter(n -> n.getRecipientUsername().equals(me.getUsername()))
                    .sorted(Comparator.comparing(Notification::getCreatedAt).reversed())
                    .toList();
        });
    }

    public long unreadCount(Session session) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            return s.store.notifications().values().stream()
                    .filter(n -> n.getRecipientUsername().equals(me.getUsername()) && !n.isRead())
                    .count();
        });
    }

    public void markRead(Session session, String notificationId) {
        s.store.write(() -> {
            User me = s.guard.require(session);
            Notification n = s.store.notifications().get(notificationId);
            if (n != null && n.getRecipientUsername().equals(me.getUsername())) n.setRead(true);
        });
    }

    public void markAllRead(Session session) {
        s.store.write(() -> {
            User me = s.guard.require(session);
            s.store.notifications().values().stream()
                    .filter(n -> n.getRecipientUsername().equals(me.getUsername()))
                    .forEach(n -> n.setRead(true));
        });
    }

    // ---------------------------------------------------------------- internal (call inside a write)

    void send(String to, NotificationCategory category, String title, String message,
              RelatedType relatedType, String relatedId) {
        Notification n = new Notification(s.store.nextId("N"), to, category, title, message, s.now(),
                relatedType, relatedId);
        s.store.notifications().put(n.getId(), n);
    }

    void sendToAdmins(NotificationCategory category, String title, String message,
                      RelatedType relatedType, String relatedId) {
        s.store.users().values().stream()
                .filter(u -> u.getRole() == UserRole.ADMIN && u.isActive())
                .forEach(a -> send(a.getUsername(), category, title, message, relatedType, relatedId));
    }
}
