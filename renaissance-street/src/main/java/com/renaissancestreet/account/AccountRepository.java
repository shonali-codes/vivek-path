package com.renaissancestreet.account;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Creates the account on first sign-in and refreshes email and name on later ones.
     * A single statement, so two simultaneous first sign-ins still produce one account.
     */
    public Account signIn(String googleSub, String email, String displayName) {
        return jdbc.sql("""
                        INSERT INTO users (google_sub, email, display_name)
                        VALUES (:sub, :email, :name)
                        ON CONFLICT (google_sub) DO UPDATE
                            SET email = EXCLUDED.email, display_name = EXCLUDED.display_name
                        RETURNING id, display_name
                        """)
                .param("sub", googleSub)
                .param("email", email)
                .param("name", displayName)
                .query(Account.class)
                .single();
    }

    public boolean isArtist(long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM artists WHERE user_id = :id)")
                .param("id", userId)
                .query(Boolean.class)
                .single();
    }

    public boolean isAdmin(long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND is_admin)")
                .param("id", userId)
                .query(Boolean.class)
                .single();
    }

    /** Safe to repeat: an account that is already an artist stays as it is. */
    public void becomeArtist(long userId) {
        jdbc.sql("INSERT INTO artists (user_id) VALUES (:id) ON CONFLICT (user_id) DO NOTHING")
                .param("id", userId)
                .update();
    }
}
