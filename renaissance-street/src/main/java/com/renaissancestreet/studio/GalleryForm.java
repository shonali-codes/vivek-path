package com.renaissancestreet.studio;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

record GalleryForm(
        @NotNull(message = "Give your gallery a name.")
        @Size(max = 80, message = "Keep the name to 80 characters.")
        String galleryName,

        @NotNull(message = "Choose a username.")
        @Pattern(regexp = "[a-z0-9](-?[a-z0-9]){2,29}",
                message = "Use at least 3 letters or numbers, with single hyphens between them if you like.")
        @Size(max = 30, message = "Keep the username to 30 characters.")
        String username,

        @Pattern(regexp = "[\\p{L}\\p{M}\\p{N}._·-]{3,30}", message = "That doesn’t look like a YouTube handle.")
        String youtubeHandle,

        @Size(max = 2000, message = "Keep the bio to 2,000 characters.")
        String bio,

        // No dots after the @: that form (number@IFSC.ifsc.npci) contains a bank account number.
        @Pattern(regexp = "[A-Za-z0-9._-]{2,100}@[A-Za-z][A-Za-z0-9]{1,63}",
                message = "A UPI ID looks like name@bank. Never enter an account or card number.")
        String upiId) {

    GalleryForm {
        galleryName = Text.tidy(galleryName);
        username = Text.tidy(username);
        username = username == null ? null : username.toLowerCase(Locale.ROOT);
        youtubeHandle = Text.tidy(youtubeHandle);
        youtubeHandle = youtubeHandle != null && youtubeHandle.startsWith("@") ? youtubeHandle.substring(1) : youtubeHandle;
        bio = Text.tidy(bio);
        upiId = Text.tidy(upiId);
    }
}
