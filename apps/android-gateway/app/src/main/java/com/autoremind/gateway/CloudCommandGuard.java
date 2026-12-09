package com.autoremind.gateway;

import java.time.Instant;
/** Validation boundary for a future authenticated relay adapter. Not currently network-wired. */
public final class CloudCommandGuard {
    /** Implement with an atomic durable reservation; in-memory replay tracking is not sufficient. */
    public interface ReplayStore { boolean reserveOnce(String commandId); }
    public static final class Command {
        public final String id, recipient, message;
        public final Instant expiresAt;
        public Command(String id, String recipient, String message, Instant expiresAt) { this.id=id; this.recipient=recipient; this.message=message; this.expiresAt=expiresAt; }
    }
    private final ReplayStore replayStore;
    public CloudCommandGuard(ReplayStore replayStore) { this.replayStore = replayStore; }
    public synchronized boolean accept(Command command, Instant now, boolean localMode, boolean deviceAuthenticated,
                                       String approvedRecipient, String approvedMessage, boolean consent) {
        if (localMode || !deviceAuthenticated || !consent || command == null || command.id == null || command.id.isBlank() || command.id.length() > 128) return false;
        if (command.expiresAt == null || !command.expiresAt.isAfter(now) || command.expiresAt.isAfter(now.plusSeconds(300))) return false;
        if (!Validation.isPhoneValid(command.recipient) || !Validation.isMessageValid(command.message)) return false;
        if (!command.recipient.equals(approvedRecipient) || !command.message.equals(approvedMessage)) return false;
        return replayStore.reserveOnce(command.id);
    }
}
