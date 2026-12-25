package com.clouddoc.identity.handlers;

import com.clouddoc.identity.exceptions.EmailAlreadyRegisteredException;
import com.clouddoc.identity.exceptions.InvalidCredentialsException;
import com.clouddoc.identity.exceptions.PasswordTooLongException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class IdentityExceptionHandler {

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    ProblemDetail handleEmailAlreadyRegistered() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "An account with this email already exists");
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail handleInvalidCredentials() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid email or password");
    }

    @ExceptionHandler(PasswordTooLongException.class)
    ProblemDetail handlePasswordTooLong() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Password exceeds the supported byte length");
    }
}
