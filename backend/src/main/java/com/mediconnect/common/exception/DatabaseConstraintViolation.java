package com.mediconnect.common.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

public final class DatabaseConstraintViolation {

    private DatabaseConstraintViolation() {
    }

    public static boolean isViolationOf(
            DataIntegrityViolationException exception, String constraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                if (constraintName.equals(violation.getConstraintName())) {
                    return true;
                }
            }
        }
        return false;
    }
}
