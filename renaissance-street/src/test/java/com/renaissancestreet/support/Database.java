package com.renaissancestreet.support;

import org.springframework.jdbc.core.simple.JdbcClient;

public final class Database {

    private Database() {
    }

    public static void clear(JdbcClient jdbc) {
        // The audit log refuses to be emptied, so a test has to take its guard down as the table's owner.
        jdbc.sql("""
                ALTER TABLE admin_audit DISABLE TRIGGER USER;
                TRUNCATE users, artists, works, reviews, admin_audit;
                ALTER TABLE admin_audit ENABLE TRIGGER USER;
                DELETE FROM policy_versions WHERE version <> 'draft-1';
                """).update();
    }

    public static long count(JdbcClient jdbc, String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}
