package com.hkust.marketplace.services;

/**
 * A business-rule failure whose message is safe and meant to be shown to the user
 * (for example "This listing is no longer available.").
 */
public class ServiceException extends RuntimeException {
    public ServiceException(String message) {
        super(message);
    }
}
