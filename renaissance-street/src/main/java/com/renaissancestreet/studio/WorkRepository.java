package com.renaissancestreet.studio;

import com.renaissancestreet.studio.Work.Status;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class WorkRepository {

    private static final RowMapper<Work> WORK = (row, n) -> new Work(
            row.getLong("id"), row.getLong("artist_id"), row.getString("title"), row.getInt("length_minutes"),
            row.getString("context_note"), Status.valueOf(row.getString("status").toUpperCase(Locale.ROOT)));

    private final JdbcClient jdbc;

    WorkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    long addDraft(long artistId, WorkForm form, String cdnVideoId) {
        return jdbc.sql("""
                        INSERT INTO works (artist_id, title, length_minutes, context_note, cdn_video_id)
                        VALUES (:artistId, :title, :length, :context, :video)
                        RETURNING id
                        """)
                .param("artistId", artistId)
                .param("title", form.title())
                .param("length", form.lengthMinutes())
                .param("context", form.contextNote())
                .param("video", cdnVideoId)
                .query(Long.class)
                .single();
    }

    /** Changes a draft, and hands it to review if asked. Anything past draft is left untouched. */
    void updateDraft(long id, WorkForm form, boolean submit) {
        jdbc.sql("""
                        UPDATE works
                        SET title = :title, length_minutes = :length, context_note = :context, status = :status
                        WHERE id = :id AND status = 'draft'
                        """)
                .param("id", id)
                .param("title", form.title())
                .param("length", form.lengthMinutes())
                .param("context", form.contextNote())
                .param("status", submit ? "pending" : "draft")
                .update();
    }

    Optional<Work> find(long id) {
        return jdbc.sql("SELECT * FROM works WHERE id = :id").param("id", id).query(WORK).optional();
    }

    /** One page of an artist's works, newest first. Pages count from 1. */
    List<Work> page(long artistId, int page, int size) {
        return jdbc.sql("""
                        SELECT * FROM works WHERE artist_id = :artistId
                        ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset
                        """)
                .param("artistId", artistId)
                .param("size", size)
                .param("offset", (page - 1L) * size)
                .query(WORK)
                .list();
    }

    int count(long artistId) {
        return jdbc.sql("SELECT count(*) FROM works WHERE artist_id = :artistId")
                .param("artistId", artistId).query(Integer.class).single();
    }

    int addedInLastDay(long artistId) {
        return jdbc.sql("""
                        SELECT count(*) FROM works
                        WHERE artist_id = :artistId AND created_at > now() - INTERVAL '24 hours'
                        """)
                .param("artistId", artistId).query(Integer.class).single();
    }
}
