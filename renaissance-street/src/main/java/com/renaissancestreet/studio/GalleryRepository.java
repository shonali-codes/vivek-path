package com.renaissancestreet.studio;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class GalleryRepository {

    private final JdbcClient jdbc;

    GalleryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Gallery ofUser(long userId) {
        return jdbc.sql("""
                        SELECT id, user_id, gallery_name, username, youtube_handle, bio, upi_id
                        FROM artists WHERE user_id = :userId
                        """)
                .param("userId", userId)
                .query(Gallery.class)
                .single();
    }

    /**
     * A changed YouTube handle has to be checked by a reviewer again.
     *
     * @throws org.springframework.dao.DuplicateKeyException if the username is taken
     */
    void save(long id, GalleryForm form) {
        jdbc.sql("""
                        UPDATE artists
                        SET gallery_name = :galleryName, username = :username,
                            youtube_handle_checked_at = CASE
                                WHEN youtube_handle = :youtubeHandle THEN youtube_handle_checked_at END,
                            youtube_handle = :youtubeHandle, bio = :bio, upi_id = :upiId
                        WHERE id = :id
                        """)
                .param("id", id)
                .param("galleryName", form.galleryName())
                .param("username", form.username())
                .param("youtubeHandle", form.youtubeHandle())
                .param("bio", form.bio())
                .param("upiId", form.upiId())
                .update();
    }
}
