package com.renaissancestreet.studio;

/** An artist's gallery. Everything but the ids is empty until they set it up. */
record Gallery(long id, long userId, String galleryName, String username,
               String youtubeHandle, String bio, String upiId) {

    public boolean isSetUp() {
        return username != null;
    }

    GalleryForm toForm() {
        return new GalleryForm(galleryName, username, youtubeHandle, bio, upiId);
    }
}
