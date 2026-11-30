package com.dementiahelper.identity;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may read about admin and reviewer accounts. No access checks: callers decide. */
@Service
public class Users {

    private final AppUserRepository users;

    Users(AppUserRepository users) {
        this.users = users;
    }

    /** A user's login email, or null if there's no such user or the identity provider didn't share one. */
    @Transactional(readOnly = true)
    public String email(UUID userId) {
        return users.findById(userId).map(AppUser::getEmail).orElse(null);
    }
}
