package com.renaissancestreet.video;

import java.io.InputStream;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.LoggerFactory;

/** For development and tests: hands out an id and discards the video. */
class LocalStubVideoStorage implements VideoStorage {

    LocalStubVideoStorage() {
        LoggerFactory.getLogger(getClass()).warn("Stub video storage is on: uploaded videos are thrown away");
    }

    @Override
    public String store(String title, InputStream video, long size) {
        return "stub-" + UUID.randomUUID();
    }

    @Override
    public Optional<URI> privatePlayer(String videoId) {
        return Optional.empty();
    }
}
