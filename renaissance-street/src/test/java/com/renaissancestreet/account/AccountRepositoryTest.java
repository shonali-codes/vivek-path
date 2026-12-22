package com.renaissancestreet.account;

import static com.renaissancestreet.support.Database.count;
import static org.assertj.core.api.Assertions.assertThat;

import com.renaissancestreet.support.Database;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class AccountRepositoryTest {

    @Autowired AccountRepository accounts;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void clear() {
        Database.clear(jdbc);
    }

    @Test
    void returningPersonKeepsTheirAccountWhenEmailAndNameChange() {
        Account first = accounts.signIn("sub-1", "old@example.com", "Old Name");
        Account later = accounts.signIn("sub-1", "new@example.com", "New Name");

        assertThat(later).isEqualTo(new Account(first.id(), "New Name"));
        assertThat(count(jdbc, "users")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT email FROM users").query(String.class).single())
                .isEqualTo("new@example.com");
    }

    @Test
    void sameEmailOnAnotherGoogleIdentityIsAnotherAccount() {
        Account one = accounts.signIn("sub-1", "shared@example.com", "One");
        Account two = accounts.signIn("sub-2", "shared@example.com", "Two");

        assertThat(two.id()).isNotEqualTo(one.id());
    }

    @Test
    void simultaneousFirstSignInsMakeOneAccount() throws Exception {
        var attempts = new ArrayList<Callable<Account>>();
        for (int i = 0; i < 16; i++) {
            attempts.add(() -> accounts.signIn("sub-1", "a@example.com", "A"));
        }
        var ids = new HashSet<Long>();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(attempts)) {
                ids.add(result.get().id());
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(count(jdbc, "users")).isEqualTo(1);
    }

    @Test
    void becomingAnArtistTwiceIsHarmless() {
        long id = accounts.signIn("sub-1", "a@example.com", "A").id();
        assertThat(accounts.isArtist(id)).isFalse();

        accounts.becomeArtist(id);
        accounts.becomeArtist(id);

        assertThat(accounts.isArtist(id)).isTrue();
        assertThat(count(jdbc, "artists")).isEqualTo(1);
    }
}
