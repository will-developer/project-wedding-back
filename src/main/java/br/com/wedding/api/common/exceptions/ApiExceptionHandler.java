package br.com.wedding.api.common.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GuestNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteGroupNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteRemovalConflictException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCategoryNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCategoryChangedException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutConflictException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutUnavailableException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.RsvpDeadlinePassedException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.ReceptionDetailsRequiredException;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail invalidCredentials() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                "Invalid invitation credentials or session.");
    }

    @ExceptionHandler(EventNotFoundException.class)
    public ProblemDetail eventNotFound(EventNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ReceptionDetailsRequiredException.class)
    public ProblemDetail receptionDetailsRequired(ReceptionDetailsRequiredException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(InviteGroupNotFoundException.class)
    public ProblemDetail inviteGroupNotFound(InviteGroupNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(GuestNotFoundException.class)
    public ProblemDetail guestNotFound(GuestNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InviteRemovalConflictException.class)
    public ProblemDetail inviteRemovalConflict(InviteRemovalConflictException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        problem.setProperty("code", exception.getCode());
        return problem;
    }

    @ExceptionHandler(GiftNotFoundException.class)
    public ProblemDetail giftNotFound(GiftNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(GiftCategoryNotFoundException.class)
    public ProblemDetail giftCategoryNotFound(GiftCategoryNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(GiftCheckoutConflictException.class)
    public ProblemDetail giftCheckoutConflict(GiftCheckoutConflictException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        if (exception.getCode() != null) {
            problem.setProperty("code", exception.getCode());
        }
        return problem;
    }

    @ExceptionHandler(GiftCheckoutUnavailableException.class)
    public ProblemDetail giftCheckoutUnavailable(GiftCheckoutUnavailableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(MercadoPagoCheckoutException.Rejected.class)
    public ProblemDetail giftCheckoutRejected() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "The checkout provider rejected the payment link request.");
        problem.setProperty("code", "checkout_rejected");
        return problem;
    }

    @ExceptionHandler(MercadoPagoCheckoutException.class)
    public ProblemDetail giftCheckoutGatewayFailure() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "The checkout provider could not create the payment link. Retry the same checkout request.");
    }

    @ExceptionHandler(GiftCategoryChangedException.class)
    public ProblemDetail giftCategoryChanged(GiftCategoryChangedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(RsvpDeadlinePassedException.class)
    public ProblemDetail rsvpDeadlinePassed(RsvpDeadlinePassedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail persistenceConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation
                    && "gift_order_item_gift_fk".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "A gift in this category is linked to an order. Move it to another category before deleting.");
            }
            if (cause instanceof ConstraintViolationException violation
                    && "gift_category_event_fk".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "The gift category changed or is still in use. Refresh the categories before trying again.");
            }
            if (cause instanceof ConstraintViolationException violation
                    && "gift_category_event_name_unique".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "A gift category with this name already exists in this event.");
            }
            if (cause instanceof ConstraintViolationException violation
                    && "event_singleton".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "A wedding is already registered. Only one event is allowed.");
            }
            if (cause instanceof ConstraintViolationException violation
                    && "invite_group_invite_code_key".equals(violation.getConstraintName())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                        "An invitation with this code already exists. Please try again.");
            }
            cause = cause.getCause();
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "The data could not be saved.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalidFields(MethodArgumentNotValidException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Check the required fields and their formats.");
        Map<String, String> fields = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        problem.setProperty("errors", fields);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail invalidJson() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Invalid JSON or field format.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail invalidParameter() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Invalid URL parameter. Check identifier and parameter formats.");
    }
}
