package edu.nju.jap.model.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record BindEmailRequest(@NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 128) String currentPassword) {
    public BindEmailRequest {
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
