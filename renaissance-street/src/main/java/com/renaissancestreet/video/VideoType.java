package com.renaissancestreet.video;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Recognises video files by their first bytes, since names and declared types can be anything. */
public final class VideoType {

    /** What the browser's file picker should offer; {@link #isVideo} makes the decision. */
    public static final String ACCEPT = "video/mp4,video/quicktime,video/webm,video/x-matroska,.mp4,.m4v,.mov,.webm,.mkv";

    private static final Set<String> QUICKTIME_ATOMS = Set.of("moov", "mdat", "wide");
    /** Photos and audio that share MP4's container. */
    private static final Set<String> NOT_VIDEO =
            Set.of("heic", "heix", "mif1", "msf1", "avif", "avis", "crx ", "M4A ", "M4B ");

    private VideoType() {
    }

    /** True for MP4, MOV, WebM and MKV. */
    public static boolean isVideo(InputStream file) throws IOException {
        String start = new String(file.readNBytes(12), StandardCharsets.ISO_8859_1);
        if (start.length() < 12) {
            return false;
        }
        if (start.startsWith("\u001a\u0045\u00df\u00a3")) { // WebM, MKV
            return true;
        }
        String atom = start.substring(4, 8);
        return QUICKTIME_ATOMS.contains(atom)
                || atom.equals("ftyp") && !NOT_VIDEO.contains(start.substring(8, 12));
    }
}
