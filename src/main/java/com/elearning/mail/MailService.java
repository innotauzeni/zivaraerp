package com.elearning.mail;

import com.elearning.common.util.Paging;
import com.elearning.settings.SiteSettings;
import com.elearning.settings.SiteSettingsService;
import com.elearning.settings.SiteSettingsService.Snapshot;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Properties;

/**
 * Sends branded emails through the SMTP server configured in Branding & email. Sending happens in the background
 * after the current transaction commits; every attempt is logged. When a test recipient is set, all mail goes there.
 */
@Slf4j
@Service
public class MailService {
    private final SiteSettingsService settings;
    private final EmailLogRepository logs;
    private final ThreadPoolTaskExecutor executor;
    private final TransactionTemplate tx;

    public MailService(SiteSettingsService settings, EmailLogRepository logs, TransactionTemplate tx,
                       @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.settings = settings;
        this.logs = logs;
        this.executor = executor;
        this.tx = tx;
    }

    public record LogEntry(Long id, String toAddress, String originalTo, String subject, String template, EmailLog.Status status, String error,
                           LocalDateTime createdAt) {
    }

    public record SendResult(boolean sent, String error, String deliveredTo) {
    }

    public boolean isEnabled() {
        return settings.get().mailEnabled();
    }

    /** Queues an email; it is sent after the surrounding transaction commits (or now, when there is none). */
    public void send(String to, String template, EmailTemplates.Content content) {
        if (to == null || to.isBlank() || !isEnabled()) return;
        Runnable task = () -> {
            try { deliver(to, template, content); } catch (RuntimeException e) { log.warn("Email {} to {} failed: {}", template, to, e.getMessage()); }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { executor.execute(task); }
            });
        } else {
            executor.execute(task);
        }
    }

    /** Sends right now and reports the result (used by "Send test email"). */
    public SendResult deliver(String to, String template, EmailTemplates.Content content) {
        Snapshot s = settings.get();
        String actualTo = s.mailTestRecipient() != null ? s.mailTestRecipient() : to;
        String subject = content.heading() + " · " + s.siteName();
        EmailLog entry = new EmailLog();
        entry.setToAddress(actualTo);
        entry.setOriginalTo(actualTo.equalsIgnoreCase(to) ? null : to);
        entry.setSubject(subject.length() > 300 ? subject.substring(0, 300) : subject);
        entry.setTemplate(template);
        if (!s.mailEnabled() || s.smtpHost() == null || s.mailFromAddress() == null) {
            entry.setStatus(EmailLog.Status.SKIPPED);
            entry.setError("Email is switched off or not configured");
            save(entry);
            return new SendResult(false, entry.getError(), actualTo);
        }
        try {
            JavaMailSenderImpl sender = sender(s);
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());
            h.setFrom(new InternetAddress(s.mailFromAddress(), s.mailFromName() != null ? s.mailFromName() : s.siteName(), StandardCharsets.UTF_8.name()));
            if (s.supportEmail() != null) h.setReplyTo(s.supportEmail());
            h.setTo(actualTo);
            h.setSubject(subject);
            h.setText(EmailTemplates.text(s, content), EmailTemplates.html(s, content));
            sender.send(msg);
            entry.setStatus(EmailLog.Status.SENT);
            save(entry);
            return new SendResult(true, null, actualTo);
        } catch (Exception e) {
            String err = rootMessage(e);
            entry.setStatus(EmailLog.Status.FAILED);
            entry.setError(err.length() > 1000 ? err.substring(0, 1000) : err);
            save(entry);
            return new SendResult(false, err, actualTo);
        }
    }

    private static JavaMailSenderImpl sender(Snapshot s) {
        JavaMailSenderImpl m = new JavaMailSenderImpl();
        m.setHost(s.smtpHost());
        SiteSettings.SmtpSecurity sec = s.smtpSecurity() == null ? SiteSettings.SmtpSecurity.STARTTLS : s.smtpSecurity();
        m.setPort(s.smtpPort() != null ? s.smtpPort() : sec == SiteSettings.SmtpSecurity.SSL ? 465 : 587);
        m.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties p = m.getJavaMailProperties();
        if (s.smtpUsername() != null) {
            m.setUsername(s.smtpUsername());
            m.setPassword(s.smtpPassword());
            p.put("mail.smtp.auth", "true");
        }
        switch (sec) {
            case STARTTLS -> { p.put("mail.smtp.starttls.enable", "true"); p.put("mail.smtp.starttls.required", "true"); }
            case SSL -> { p.put("mail.smtp.ssl.enable", "true"); }
            case NONE -> { }
        }
        p.put("mail.smtp.connectiontimeout", "15000");
        p.put("mail.smtp.timeout", "20000");
        p.put("mail.smtp.writetimeout", "20000");
        return m;
    }

    private void save(EmailLog entry) {
        try { tx.executeWithoutResult(st -> logs.save(entry)); } catch (RuntimeException e) { log.warn("Could not log email: {}", e.getMessage()); }
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        return t == e ? m : e.getClass().getSimpleName() + ": " + m;
    }

    @Transactional(readOnly = true)
    public Page<LogEntry> log(EmailLog.Status status, String q, int page, int size) {
        return logs.search(status, Paging.like(q), Paging.of(page, size)).map(e -> new LogEntry(e.getId(), e.getToAddress(), e.getOriginalTo(),
                e.getSubject(), e.getTemplate(), e.getStatus(), e.getError(), e.getCreatedAt()));
    }

    /** Keeps 90 days of email history. */
    public void purgeOld() {
        tx.executeWithoutResult(s -> logs.purgeBefore(LocalDateTime.now().minusDays(90)));
    }
}
