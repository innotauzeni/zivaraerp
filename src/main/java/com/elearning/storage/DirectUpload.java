package com.elearning.storage;

import java.time.Instant;

/** A pre-signed URL the browser can PUT the file to directly, bypassing the API server. */
public record DirectUpload(String key, String uploadUrl, String method, String contentType, Instant expiresAt) {
}
