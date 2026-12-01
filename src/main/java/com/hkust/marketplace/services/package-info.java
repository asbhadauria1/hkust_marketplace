/**
 * The API layer: every business rule of the three portals, reached through {@link
 * com.hkust.marketplace.services.Services#get()}. Each method checks the caller's session, and
 * invalid input is reported as a {@link com.hkust.marketplace.services.ValidationException}
 * listing every problem.
 */
package com.hkust.marketplace.services;
