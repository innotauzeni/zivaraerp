package com.elearning.certificate.service;

import com.elearning.certificate.entity.Certificate;
import com.lowagie.text.*;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Draws the certificate as a landscape A4 PDF (OpenPDF, built-in fonts, no external assets). */
@Component
public class CertificatePdf {
    private static final Color INDIGO = new Color(0x5b, 0x4c, 0xf0);
    private static final Color INK = new Color(0x14, 0x17, 0x26);
    private static final Color MUTED = new Color(0x5d, 0x64, 0x80);
    private static final Color GOLD = new Color(0xc9, 0xa2, 0x27);
    private static final Color PAPER = new Color(0xfb, 0xfa, 0xff);

    private final com.elearning.settings.SiteSettingsService settings;

    public CertificatePdf(com.elearning.settings.SiteSettingsService settings) {
        this.settings = settings;
    }

    public byte[] render(Certificate c, String verifyUrl) {
        String brand = settings.get().siteName();
        Color brandColor;
        try { brandColor = settings.get().primaryAwt(); } catch (RuntimeException e) { brandColor = INDIGO; }
        byte[] logo = settings.logoBytes();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Rectangle page = PageSize.A4.rotate();
            Document doc = new Document(page, 0, 0, 0, 0);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Certificate - " + c.getCourseTitle());
            doc.addAuthor(brand);
            doc.open();
            PdfContentByte cb = writer.getDirectContent();
            float w = page.getWidth(), h = page.getHeight(), cx = w / 2;

            BaseFont sans = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, false);
            BaseFont sansBold = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, false);
            BaseFont serifBold = BaseFont.createFont(BaseFont.TIMES_BOLD, BaseFont.WINANSI, false);
            BaseFont serifItalic = BaseFont.createFont(BaseFont.TIMES_ITALIC, BaseFont.WINANSI, false);

            // paper + frames
            cb.setColorFill(PAPER);
            cb.rectangle(0, 0, w, h);
            cb.fill();
            cb.setColorStroke(brandColor);
            cb.setLineWidth(6);
            cb.rectangle(22, 22, w - 44, h - 44);
            cb.stroke();
            cb.setColorStroke(GOLD);
            cb.setLineWidth(1.2f);
            cb.rectangle(34, 34, w - 68, h - 68);
            cb.stroke();
            // corner accents
            cb.setColorFill(brandColor);
            for (float[] p : new float[][]{{22, h - 22, 1, -1}, {w - 22, h - 22, -1, -1}, {22, 22, 1, 1}, {w - 22, 22, -1, 1}}) {
                cb.moveTo(p[0], p[1]);
                cb.lineTo(p[0] + 70 * p[2], p[1]);
                cb.lineTo(p[0], p[1] + 70 * p[3]);
                cb.closePath();
                cb.fill();
            }

            if (logo != null) {
                try {
                    com.lowagie.text.Image img = com.lowagie.text.Image.getInstance(logo);
                    img.scaleToFit(160, 46);
                    img.setAbsolutePosition(cx - img.getScaledWidth() / 2, h - 82);
                    cb.addImage(img);
                } catch (Exception ignored) { }
            }
            text(cb, sansBold, 13, brandColor, brand.toUpperCase(Locale.ROOT), cx, h - 92 - (logo != null ? 14 : 0), 4);
            text(cb, serifBold, 38, INK, "CERTIFICATE OF COMPLETION", cx, h - 150, 2);
            text(cb, serifItalic, 17, MUTED, "This is to certify that", cx, h - 200, 0);
            text(cb, serifBold, 42, brandColor, c.getLearnerName(), cx, h - 255, 0);
            cb.setColorStroke(GOLD);
            cb.setLineWidth(1);
            cb.moveTo(cx - 220, h - 270);
            cb.lineTo(cx + 220, h - 270);
            cb.stroke();
            text(cb, serifItalic, 17, MUTED, "has successfully completed the course", cx, h - 305, 0);

            // course title, wrapped inside a box
            ColumnText title = new ColumnText(cb);
            Paragraph p = new Paragraph(c.getCourseTitle(), new Font(sansBold, 24, Font.NORMAL, INK));
            p.setAlignment(Element.ALIGN_CENTER);
            title.setSimpleColumn(120, h - 395, w - 120, h - 315);
            title.addElement(p);
            title.go();

            String taught = "taught by " + c.getInstructorName()
                    + (c.getExamPercent() != null ? "   ·   final exam score " + c.getExamPercent() + "%" : "");
            text(cb, sans, 13, MUTED, taught, cx, h - 410, 0);

            // seal
            cb.setColorFill(GOLD);
            cb.circle(cx, 118, 42);
            cb.fill();
            cb.setColorStroke(Color.WHITE);
            cb.setLineWidth(1.5f);
            cb.circle(cx, 118, 34);
            cb.stroke();
            text(cb, sansBold, 10, Color.WHITE, "VERIFIED", cx, 121, 1.5f);
            text(cb, sans, 7, Color.WHITE, "CERTIFICATE", cx, 108, 1);

            // date & instructor
            String issued = c.getIssuedAt().format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));
            signature(cb, sans, sansBold, 200, 120, issued, "Date issued");
            signature(cb, sans, sansBold, w - 200, 120, c.getInstructorName(), "Instructor");

            text(cb, sans, 9, MUTED, "Certificate ID " + c.getCode() + "   ·   Verify at " + verifyUrl, cx, 52, 0);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create certificate PDF", e);
        }
    }

    private static void signature(PdfContentByte cb, BaseFont sans, BaseFont bold, float x, float y, String value, String label) {
        text(cb, bold, 13, INK, value, x, y + 8, 0);
        cb.setColorStroke(MUTED);
        cb.setLineWidth(.8f);
        cb.moveTo(x - 110, y);
        cb.lineTo(x + 110, y);
        cb.stroke();
        text(cb, sans, 10, MUTED, label, x, y - 16, 0);
    }

    private static void text(PdfContentByte cb, BaseFont font, float size, Color color, String s, float x, float y, float spacing) {
        cb.beginText();
        cb.setFontAndSize(font, size);
        cb.setColorFill(color);
        cb.setCharacterSpacing(spacing);
        float width = font.getWidthPoint(s, size) + spacing * Math.max(0, s.length() - 1);
        cb.setTextMatrix(x - width / 2, y);
        cb.showText(s);
        cb.setCharacterSpacing(0);
        cb.endText();
    }
}
