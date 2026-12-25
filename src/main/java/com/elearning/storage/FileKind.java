package com.elearning.storage;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** Allowed upload types. The stored extension comes from the content type, never the client file name. */
public enum FileKind {
    IMAGE(Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"),
            "Only JPEG, PNG or WebP images are allowed"),
    /** WebVTT subtitles. */
    CAPTIONS(Map.of("text/vtt", ".vtt"), "Subtitles must be a WebVTT (.vtt) file"),
    VIDEO(Map.of(
            "video/mp4", ".mp4",
            "video/webm", ".webm",
            "video/quicktime", ".mov"),
            "Only MP4, WebM or MOV videos are allowed"),
    DOCUMENT(Map.ofEntries(
            Map.entry("application/pdf", ".pdf"),
            Map.entry("application/zip", ".zip"),
            Map.entry("application/x-zip-compressed", ".zip"),
            Map.entry("application/msword", ".doc"),
            Map.entry("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx"),
            Map.entry("application/vnd.ms-excel", ".xls"),
            Map.entry("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx"),
            Map.entry("application/vnd.ms-powerpoint", ".ppt"),
            Map.entry("application/vnd.openxmlformats-officedocument.presentationml.presentation", ".pptx"),
            Map.entry("text/plain", ".txt"),
            Map.entry("text/csv", ".csv"),
            Map.entry("image/png", ".png"),
            Map.entry("image/jpeg", ".jpg"),
            Map.entry("audio/mpeg", ".mp3")),
            "Allowed: PDF, ZIP, Word, Excel, PowerPoint, text, CSV, images, MP3");

    private final Map<String, String> extensions;
    private final String error;

    FileKind(Map<String, String> extensions, String error) {
        this.extensions = extensions;
        this.error = error;
    }

    public String extensionFor(String contentType) {
        String ext = contentType == null ? null : extensions.get(contentType.toLowerCase());
        if (ext == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error);
        }
        return ext;
    }
}
