package com.krikbuzz.live.security;

import com.krikbuzz.live.user.entity.Role;

/** The authenticated caller, rebuilt from the signed JWT on every request. */
public record AuthUser(long id, String email, String name, Role role) {
}
