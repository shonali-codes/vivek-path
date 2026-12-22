package com.renaissancestreet.review;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only place a work can be approved. */
@Service
class ReviewDesk {

    enum Outcome { DONE, NO_LONGER_WAITING, HANDLE_NOT_CHECKED }

    record PastReview(String action, String note) {
    }

    private static final String PENDING = """
            SELECT w.id, w.title, w.length_minutes, w.context_note, w.cdn_video_id,
                   a.id AS artist_id, a.gallery_name, a.username, a.youtube_handle,
                   a.youtube_handle_checked_at IS NOT NULL AS handle_checked,
                   (SELECT count(*) FROM reviews r WHERE r.work_id = w.id) AS round
            FROM works w JOIN artists a ON a.id = w.artist_id
            WHERE w.status = 'pending'
            """;

    private final JdbcClient jdbc;
    private final AuditLog audit;

    ReviewDesk(JdbcClient jdbc, AuditLog audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Oldest first, so nobody is left waiting. */
    List<Submission> queue(int size, int offset) {
        return jdbc.sql(PENDING + " ORDER BY w.created_at, w.id LIMIT :size OFFSET :offset")
                .param("size", size).param("offset", offset)
                .query(Submission.class).list();
    }

    int waiting() {
        return jdbc.sql("SELECT count(*) FROM works WHERE status = 'pending'").query(Integer.class).single();
    }

    Optional<Submission> find(long workId) {
        return jdbc.sql(PENDING + " AND w.id = :id").param("id", workId).query(Submission.class).optional();
    }

    List<PastReview> pastReviews(long workId) {
        return jdbc.sql("SELECT action, note FROM reviews WHERE work_id = :id ORDER BY id")
                .param("id", workId).query(PastReview.class).list();
    }

    /** @param confirmedHandle the YouTube handle the reviewer says they checked, if any */
    @Transactional
    public Outcome approve(long reviewerId, long workId, int round, String confirmedHandle) {
        Optional<Submission> waiting = lock(workId, round);
        if (waiting.isEmpty()) {
            return Outcome.NO_LONGER_WAITING;
        }
        Submission work = waiting.get();
        if (work.handleNeedsChecking()) {
            if (!work.youtubeHandle().equals(confirmedHandle)) {
                return Outcome.HANDLE_NOT_CHECKED;
            }
            jdbc.sql("UPDATE artists SET youtube_handle_checked_at = now() WHERE id = :id")
                    .param("id", work.artistId()).update();
            audit.record(reviewerId, "youtube_handle.checked", "artist " + work.artistId() + " @" + confirmedHandle);
        }
        String policy = jdbc.sql("""
                        SELECT version FROM policy_versions WHERE effective_from <= now()
                        ORDER BY effective_from DESC, id DESC LIMIT 1
                        """)
                .query(String.class).single();
        jdbc.sql("""
                        UPDATE works SET status = 'approved', approved_at = now(),
                                         policy_version = :policy, reviewer_note = NULL
                        WHERE id = :id
                        """)
                .param("policy", policy).param("id", workId).update();
        saveReview(reviewerId, workId, "approve", null);
        audit.record(reviewerId, "work.approved", "work " + workId + " under policy " + policy);
        return Outcome.DONE;
    }

    @Transactional
    public Outcome sendFeedback(long reviewerId, long workId, int round, String note) {
        if (lock(workId, round).isEmpty()) {
            return Outcome.NO_LONGER_WAITING;
        }
        jdbc.sql("UPDATE works SET status = 'feedback', reviewer_note = :note WHERE id = :id")
                .param("note", note).param("id", workId).update();
        saveReview(reviewerId, workId, "feedback", note);
        audit.record(reviewerId, "work.feedback", "work " + workId);
        return Outcome.DONE;
    }

    /** Holds the work and its gallery still, then reads them, so two decisions cannot overlap. */
    private Optional<Submission> lock(long workId, int round) {
        jdbc.sql("""
                        SELECT w.id FROM works w JOIN artists a ON a.id = w.artist_id
                        WHERE w.id = :id FOR UPDATE
                        """)
                .param("id", workId).query(Long.class).optional();
        return find(workId).filter(work -> work.round() == round);
    }

    private void saveReview(long reviewerId, long workId, String action, String note) {
        jdbc.sql("""
                        INSERT INTO reviews (work_id, reviewer_id, action, note)
                        VALUES (:work, :reviewer, :action, :note)
                        """)
                .param("work", workId).param("reviewer", reviewerId)
                .param("action", action).param("note", note)
                .update();
    }
}
