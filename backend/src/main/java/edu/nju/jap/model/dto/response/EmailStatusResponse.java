package edu.nju.jap.model.dto.response;

import java.time.LocalDateTime;

public record EmailStatusResponse(String email, String pendingEmail, LocalDateTime pendingExpiresAt,
                                  boolean available) {}
