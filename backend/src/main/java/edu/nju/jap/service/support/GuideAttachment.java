package edu.nju.jap.service.support;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;

public record GuideAttachment(Path file, String name) {
    public ResponseEntity<FileSystemResource> response() {
        if (name == null || name.isBlank() || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "指南附件不存在");
        }
        String filename = name.replaceAll("[\\p{Cntrl}\"/\\\\]", "_");
        String lower = filename.toLowerCase(Locale.ROOT);
        MediaType type = lower.endsWith(".pdf") ? MediaType.APPLICATION_PDF
                : lower.endsWith(".txt") ? MediaType.TEXT_PLAIN : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(type)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, (type.equals(MediaType.APPLICATION_OCTET_STREAM)
                        ? ContentDisposition.attachment() : ContentDisposition.inline())
                        .filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(file));
    }
}
