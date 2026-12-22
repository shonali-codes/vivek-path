package com.renaissancestreet.review;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What admins did. Entries can only be added; the database refuses anything else. */
@Repository
class AuditLog {

    record Entry(String at, String actor, String action, String target) {
    }

    private final JdbcClient jdbc;

    AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Must share the action's transaction, so neither can be saved without the other. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long actorId, String action, String target) {
        jdbc.sql("INSERT INTO admin_audit (actor_id, action, target) VALUES (:actor, :action, :target)")
                .param("actor", actorId).param("action", action).param("target", target)
                .update();
    }

    /** Newest first, in Indian time. */
    List<Entry> list(int size, int offset) {
        return jdbc.sql("""
                        SELECT to_char(a.created_at AT TIME ZONE 'Asia/Kolkata', 'DD Mon YYYY, HH24:MI') AS at,
                               u.display_name AS actor, a.action, a.target
                        FROM admin_audit a JOIN users u ON u.id = a.actor_id
                        ORDER BY a.id DESC LIMIT :size OFFSET :offset
                        """)
                .param("size", size).param("offset", offset)
                .query(Entry.class).list();
    }

    int count() {
        return jdbc.sql("SELECT count(*) FROM admin_audit").query(Integer.class).single();
    }
}
