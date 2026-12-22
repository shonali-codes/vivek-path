package com.renaissancestreet.support;

import org.springframework.jdbc.core.simple.JdbcClient;

public final class Database {

    private Database() {
    }

    public static void clear(JdbcClient jdbc) {
        jdbc.sql("TRUNCATE users, artists, works").update();
    }

    public static long count(JdbcClient jdbc, String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}
