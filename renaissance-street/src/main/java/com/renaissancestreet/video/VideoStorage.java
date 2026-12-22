package com.renaissancestreet.video;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Optional;

/** Where video files live. We keep only the id it hands back. */
public interface VideoStorage {

    /**
     * Stores a video and returns its id.
     *
     * @param title label for the file in the storage provider's own console
     * @throws IOException if the video was not stored
     */
    String store(String title, InputStream video, long size) throws IOException;

    /**
     * A short-lived address of a player for one private video, for reviewers only. It must not
     * start by itself. Empty if this storage cannot play videos.
     */
    Optional<URI> privatePlayer(String videoId);
}
