package com.elearning.mail;

import com.elearning.settings.SiteSettingsService.Snapshot;

import java.time.Year;
import java.util.List;

/**
 * Branded HTML emails (inline styles, table layout — works in Gmail, Outlook and phone mail apps).
 * Everything comes from the white-label settings: name, logo, colours, contacts, footer.
 */
public final class EmailTemplates {
    private EmailTemplates() {
    }

    /** @param paragraphs plain text, escaped here; @param buttonLabel / buttonUrl optional call to action */
    public record Content(String heading, List<String> paragraphs, String buttonLabel, String buttonUrl, String note) {
    }

    public static String html(Snapshot s, Content c) {
        String primary = s.primaryColor(), accent = s.accentColor();
        StringBuilder body = new StringBuilder();
        for (String p : c.paragraphs()) {
            if (p == null || p.isBlank()) continue;
            body.append("<p style=\"margin:0 0 14px;font-size:15px;line-height:1.6;color:#334155\">")
                    .append(esc(p).replace("\n", "<br>")).append("</p>");
        }
        String button = c.buttonUrl() == null ? "" : """
                <table role="presentation" cellspacing="0" cellpadding="0" style="margin:22px 0 8px"><tr><td style="border-radius:10px;background:%s">
                <a href="%s" style="display:inline-block;padding:13px 26px;font-size:15px;font-weight:700;color:#ffffff;text-decoration:none;border-radius:10px">%s</a>
                </td></tr></table>
                <p style="margin:10px 0 0;font-size:12px;color:#94a3b8;word-break:break-all">If the button does not work, copy this link: %s</p>
                """.formatted(primary, esc(c.buttonUrl()), esc(c.buttonLabel()), esc(c.buttonUrl()));
        String note = c.note() == null ? "" : "<p style=\"margin:18px 0 0;font-size:13px;color:#64748b\">" + esc(c.note()) + "</p>";
        String logo = s.logoUrl() != null && s.logoUrl().startsWith("http")
                ? "<img src=\"" + esc(s.logoUrl()) + "\" alt=\"" + esc(s.siteName()) + "\" height=\"40\" style=\"display:block;height:40px;max-width:200px\">"
                : "<span style=\"font-size:22px;font-weight:800;color:#ffffff;letter-spacing:-0.5px\">" + esc(s.siteName()) + "</span>";
        StringBuilder contact = new StringBuilder();
        if (s.supportEmail() != null) contact.append(esc(s.supportEmail()));
        if (s.supportPhone() != null) contact.append(contact.isEmpty() ? "" : " · ").append(esc(s.supportPhone()));
        if (s.address() != null) contact.append(contact.isEmpty() ? "" : "<br>").append(esc(s.address()));
        String footer = s.footerText() != null ? esc(s.footerText()) : "© " + Year.now() + " " + esc(s.siteName());
        return """
                <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>%s</title></head>
                <body style="margin:0;padding:0;background:#f1f5f9;font-family:Segoe UI,Roboto,Helvetica,Arial,sans-serif">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background:#f1f5f9;padding:28px 12px"><tr><td align="center">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:580px;background:#ffffff;border-radius:16px;overflow:hidden;box-shadow:0 8px 30px rgba(15,23,42,.08)">
                  <tr><td style="background:%s;background-image:linear-gradient(135deg,%s,%s);padding:22px 28px">%s</td></tr>
                  <tr><td style="padding:30px 28px 26px">
                    <h1 style="margin:0 0 16px;font-size:21px;line-height:1.35;color:#0f172a">%s</h1>
                    %s%s%s
                  </td></tr>
                  <tr><td style="padding:18px 28px;background:#f8fafc;border-top:1px solid #e2e8f0;font-size:12px;line-height:1.6;color:#64748b">
                    %s%s<br><span style="color:#94a3b8">You receive this because you have an account at %s.</span>
                  </td></tr>
                </table></td></tr></table></body></html>
                """.formatted(esc(c.heading()), primary, primary, accent, logo, esc(c.heading()), body, button, note,
                contact.isEmpty() ? "" : contact + "<br>", footer, esc(s.siteName()));
    }

    public static String text(Snapshot s, Content c) {
        StringBuilder t = new StringBuilder(c.heading()).append("\n\n");
        for (String p : c.paragraphs()) if (p != null && !p.isBlank()) t.append(p).append("\n\n");
        if (c.buttonUrl() != null) t.append(c.buttonLabel()).append(": ").append(c.buttonUrl()).append("\n\n");
        if (c.note() != null) t.append(c.note()).append("\n\n");
        t.append("— ").append(s.siteName());
        if (s.supportEmail() != null) t.append(" · ").append(s.supportEmail());
        return t.toString();
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
