package edu.nju.jap.model.dto.request;

import jakarta.validation.constraints.*;
import java.util.Locale;

public record MailSettingsTestRequest(@NotNull @PositiveOrZero Long revision,
        @NotBlank @Email @Size(max = 254) @Pattern(regexp = "[^\\p{Cntrl}]*") String email) {
    public MailSettingsTestRequest {
        // Preserve raw controls so bean validation rejects them before normalization.
        if (email != null && email.chars().noneMatch(Character::isISOControl)) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }
    @Override public String toString() { return "MailSettingsTestRequest[redacted]"; }
}
