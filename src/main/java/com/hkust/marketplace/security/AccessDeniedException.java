package com.hkust.marketplace.security;

import com.hkust.marketplace.services.ServiceException;

/** Thrown when a session calls an operation its role or ownership does not allow. */
public class AccessDeniedException extends ServiceException {
    public AccessDeniedException(String message) {
        super(message);
    }
}
