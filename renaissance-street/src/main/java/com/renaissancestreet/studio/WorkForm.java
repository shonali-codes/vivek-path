package com.renaissancestreet.studio;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record WorkForm(
        @NotNull(message = "Give the work a title.")
        @Size(max = 120, message = "Keep the title to 120 characters.")
        String title,

        @NotNull(message = "Enter the length in minutes.")
        @Min(value = 1, message = "Enter at least 1 minute.")
        @Max(value = 600, message = "Enter 600 minutes or fewer.")
        Integer lengthMinutes,

        @NotNull(message = "Tell us about the work’s context and the impact you intend.")
        @Size(max = 4000, message = "Keep this to 4,000 characters.")
        String contextNote) {

    WorkForm {
        title = Text.tidy(title);
        contextNote = Text.tidy(contextNote);
    }
}
