package com.renaissancestreet.review;

/**
 * A work waiting for review.
 *
 * @param round how many times it has been reviewed before. A decision names the round it was made
 *              in, so one made on an out-of-date page is refused.
 */
record Submission(long id, String title, int lengthMinutes, String contextNote, String cdnVideoId,
                  long artistId, String galleryName, String username,
                  String youtubeHandle, boolean handleChecked, int round) {

    public boolean handleNeedsChecking() {
        return youtubeHandle != null && !handleChecked;
    }
}
