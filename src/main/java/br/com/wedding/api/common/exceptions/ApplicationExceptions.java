package br.com.wedding.api.common.exceptions;

import lombok.Getter;
import org.springframework.security.core.AuthenticationException;

public final class ApplicationExceptions {

    private ApplicationExceptions() {
    }

    public static class EventNotFoundException extends RuntimeException {

        public EventNotFoundException() {
            super("The event was not found.");
        }
    }

    public static class ReceptionDetailsRequiredException extends RuntimeException {

        public ReceptionDetailsRequiredException() {
            super("Reception location and Maps URL are required when the reception is at a different location.");
        }
    }

    public static class InviteGroupNotFoundException extends RuntimeException {

        public InviteGroupNotFoundException() {
            super("The invitation group was not found in this event.");
        }
    }

    public static class GuestNotFoundException extends RuntimeException {

        public GuestNotFoundException() {
            super("The guest was not found in this invitation.");
        }
    }

    public static class InviteRemovalConflictException extends RuntimeException {
        @Getter
        private final String code;

        public InviteRemovalConflictException(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    public static class GiftNotFoundException extends RuntimeException {

        public GiftNotFoundException() {
            super("The gift was not found in this event.");
        }
    }

    public static class GiftCheckoutConflictException extends RuntimeException {
        @Getter
        private final String code;

        public GiftCheckoutConflictException(String message) {
            this(message, null);
        }

        public GiftCheckoutConflictException(String message, String code) {
            super(message);
            this.code = code;
        }
    }

    public static class GiftCheckoutUnavailableException extends RuntimeException {
        public GiftCheckoutUnavailableException() {
            super("Gift checkout is temporarily unavailable.");
        }
    }

    public static class GiftCategoryNotFoundException extends RuntimeException {
        public GiftCategoryNotFoundException() {
            super("The gift category was not found in this event.");
        }
    }

    public static class GiftCategoryChangedException extends RuntimeException {
        public GiftCategoryChangedException() {
            super("The gifts in this category changed. Review the gift count before confirming deletion again.");
        }
    }

    public static class RsvpDeadlinePassedException extends RuntimeException {

        public RsvpDeadlinePassedException() {
            super("The RSVP deadline has passed.");
        }
    }

    public static class GuestLoginLimitException extends AuthenticationException {

        public GuestLoginLimitException() {
            super("Too many invitation login attempts.");
        }
    }

    public static class GuestLoginPayloadException extends AuthenticationException {

        public GuestLoginPayloadException() {
            super("Invalid invitation login payload.");
        }
    }

    public static class GuestTurnstileRequiredException extends AuthenticationException {

        public GuestTurnstileRequiredException() {
            super("Turnstile verification is required.");
        }
    }

}
