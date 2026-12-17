package com.galaxyhub.auth;

import java.util.UUID;

/** The authenticated customer (from the gh_session cookie). Add as a controller parameter to require login. */
public record AuthCustomer(UUID id) {}
