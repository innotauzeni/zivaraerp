package com.elearning.certificate.controller;

import com.elearning.certificate.service.CertificateService;
import com.elearning.certificate.service.CertificateService.CertificateStatus;
import com.elearning.certificate.service.CertificateService.CertificateView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class CertificateController {
    private final CertificateService certificateService;

    @GetMapping("/certificates/mine")
    public List<CertificateView> mine(Authentication auth) { return certificateService.mine(auth.getName()); }

    /** What's left before the certificate (for the course player). */
    @GetMapping("/courses/{courseId}/certificate")
    public CertificateStatus status(@PathVariable Long courseId, Authentication auth) {
        return certificateService.status(courseId, auth.getName());
    }

    @PostMapping("/courses/{courseId}/certificate")
    public CertificateView claim(@PathVariable Long courseId, Authentication auth) {
        return certificateService.claim(courseId, auth.getName());
    }

    /** Public: anyone can check a certificate by its code. */
    @GetMapping("/certificates/{code}/verify")
    public CertificateView verify(@PathVariable String code) { return certificateService.verify(code); }

    /** Public PDF (the code is unguessable and meant to be shared, like a LinkedIn link). */
    @GetMapping("/certificates/{code}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String code, @RequestParam(defaultValue = "false") boolean download) {
        byte[] bytes = certificateService.pdf(code);
        ContentDisposition cd = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename("certificate-" + code + ".pdf").build();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString()).body(bytes);
    }
}
