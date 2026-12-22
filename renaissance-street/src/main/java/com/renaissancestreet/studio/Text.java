package com.renaissancestreet.studio;

/** Tidies what people type before it is validated. */
final class Text {

    private Text() {
    }

    /** Trims, gives line breaks one form (browsers send two characters), and turns blank into null. */
    static String tidy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip().replace("\r\n", "\n");
    }
}
