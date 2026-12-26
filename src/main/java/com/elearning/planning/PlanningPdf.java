package com.elearning.planning;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.elearning.course.entity.ClassLevel;
import com.elearning.settings.SiteSettingsService;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.ColumnText;

/** Printable PDFs of Detailed Lesson Plans (A4 portrait) and Schemes of Work (A4 landscape), in the layout Zimbabwean schools use. */
@Component
public class PlanningPdf {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);
    private static final Color INK = new Color(0x14, 0x17, 0x26);
    private static final Color MUTED = new Color(0x5d, 0x64, 0x80);
    private static final Color LINE = new Color(0xc9, 0xce, 0xdc);
    private static final Color SHADE = new Color(0xf1, 0xf3, 0xf8);

    private final SiteSettingsService settings;
    private final PlanningService planning;

    public PlanningPdf(SiteSettingsService settings, PlanningService planning) {
        this.settings = settings;
        this.planning = planning;
    }

    public byte[] lessonPlan(LessonPlan p) {
        Color brand = brand();
        Font title = new Font(Font.HELVETICA, 15, Font.BOLD, brand), h = new Font(Font.HELVETICA, 10, Font.BOLD, INK),
                label = new Font(Font.HELVETICA, 8.5f, Font.BOLD, MUTED), body = new Font(Font.HELVETICA, 9.5f, Font.NORMAL, INK),
                small = new Font(Font.HELVETICA, 8, Font.NORMAL, MUTED);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 40, 44);
            PdfWriter w = PdfWriter.getInstance(doc, out);
            w.setPageEvent(footer(small, "Detailed lesson plan · " + p.getTopic()));
            doc.open();
            String school = p.getSchoolName() != null ? p.getSchoolName() : settings.get().siteName();
            Paragraph sch = new Paragraph(school.toUpperCase(Locale.ROOT), new Font(Font.HELVETICA, 11, Font.BOLD, INK));
            sch.setAlignment(Element.ALIGN_CENTER);
            doc.add(sch);
            Paragraph t = new Paragraph("DETAILED LESSON PLAN", title);
            t.setAlignment(Element.ALIGN_CENTER);
            t.setSpacingAfter(10);
            doc.add(t);

            PdfPTable info = new PdfPTable(new float[]{1.1f, 2f, 1.1f, 2f});
            info.setWidthPercentage(100);
            kv(info, "Teacher", p.getTeacher().getFullName(), label, body);
            kv(info, "Subject", p.getSubject(), label, body);
            kv(info, "Class", join(ClassLevel.labelOf(p.getClassLevel()), p.getClassName()), label, body);
            kv(info, "Date", p.getLessonDate() == null ? "" : DATE.format(p.getLessonDate()), label, body);
            kv(info, "Time", p.getStartTime(), label, body);
            kv(info, "Duration", p.getDurationMinutes() == null ? "" : p.getDurationMinutes() + " minutes", label, body);
            kv(info, "No. of learners", p.getLearnersCount() == null ? "" : String.valueOf(p.getLearnersCount()), label, body);
            kv(info, "Scheme week", p.getSchemeWeek() == null ? "" : "Week " + p.getSchemeWeek(), label, body);
            PdfPCell topicL = cell(new Phrase("Topic", label), SHADE), topicV = cell(new Phrase(nz(p.getTopic()), h), null);
            topicV.setColspan(3);
            info.addCell(topicL); info.addCell(topicV);
            PdfPCell subL = cell(new Phrase("Sub-topic", label), SHADE), subV = cell(new Phrase(nz(p.getSubTopic()), body), null);
            subV.setColspan(3);
            info.addCell(subL); info.addCell(subV);
            doc.add(info);

            section(doc, "Objectives", "By the end of the lesson, learners should be able to:", p.getObjectives(), true, h, body, small);
            section(doc, "Competences / skills", null, p.getCompetences(), true, h, body, small);
            section(doc, "Values", null, p.getValues(), false, h, body, small);
            section(doc, "Assumed knowledge", null, p.getAssumedKnowledge(), false, h, body, small);
            section(doc, "Teaching and learning media", null, p.getMedia(), true, h, body, small);
            section(doc, "References", null, p.getReferences(), true, h, body, small);
            section(doc, "Methods", null, p.getMethods(), false, h, body, small);

            List<PlanningService.Step> steps = planning.steps(p);
            Paragraph dev = new Paragraph("Lesson development", h);
            dev.setSpacingBefore(10);
            dev.setSpacingAfter(4);
            doc.add(dev);
            PdfPTable tbl = new PdfPTable(new float[]{1.3f, 0.6f, 3f, 3f});
            tbl.setWidthPercentage(100);
            tbl.setHeaderRows(1);
            for (String head : List.of("Stage", "Time", "Teacher's activities", "Learners' activities")) tbl.addCell(cell(new Phrase(head, label), SHADE));
            if (steps.isEmpty()) {
                for (String s : List.of("Introduction", "Step 1", "Step 2", "Conclusion")) { tbl.addCell(cell(new Phrase(s, body), null)); for (int i = 0; i < 3; i++) tbl.addCell(blankCell(36)); }
            }
            for (PlanningService.Step s : steps) {
                tbl.addCell(cell(new Phrase(nz(s.stage()), new Font(Font.HELVETICA, 9.5f, Font.BOLD, INK)), null));
                tbl.addCell(cell(new Phrase(s.minutes() == null ? "" : s.minutes() + " min", body), null));
                tbl.addCell(cell(new Phrase(nz(s.teacher()), body), null));
                tbl.addCell(cell(new Phrase(nz(s.learners()), body), null));
            }
            doc.add(tbl);

            section(doc, "Assessment", null, p.getAssessment(), false, h, body, small);
            section(doc, "Homework / assignment", null, p.getHomework(), false, h, body, small);
            section(doc, "Self-evaluation (after the lesson)", "Strengths, weaknesses and the way forward", p.getEvaluation(), false, h, body, small);

            PdfPTable sign = new PdfPTable(new float[]{1, 1});
            sign.setWidthPercentage(100);
            sign.setSpacingBefore(14);
            PdfPCell c1 = cell(new Phrase(), null), c2 = cell(new Phrase(), null);
            c1.addElement(new Paragraph("Supervisor's comment", label));
            c1.addElement(new Paragraph(p.getSupervisorComment() == null ? "\n\n" : p.getSupervisorComment(), body));
            c2.addElement(new Paragraph("Checked by", label));
            c2.addElement(new Paragraph((p.getCheckedBy() == null ? "______________________" : p.getCheckedBy())
                    + "\nDate: " + (p.getCheckedAt() == null ? "____________" : DATE.format(p.getCheckedAt().toLocalDate()))
                    + "\nSignature: ______________________", body));
            sign.addCell(c1); sign.addCell(c2);
            doc.add(sign);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the lesson plan PDF", e);
        }
    }

    public byte[] scheme(SchemeOfWork s) {
        Color brand = brand();
        Font title = new Font(Font.HELVETICA, 14, Font.BOLD, brand), label = new Font(Font.HELVETICA, 8, Font.BOLD, MUTED),
                body = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, INK), bold = new Font(Font.HELVETICA, 8.5f, Font.BOLD, INK),
                small = new Font(Font.HELVETICA, 7.5f, Font.NORMAL, MUTED);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 34, 40);
            PdfWriter w = PdfWriter.getInstance(doc, out);
            w.setPageEvent(footer(small, "Scheme of work · " + s.getSubject() + " · Term " + s.getTerm() + " " + s.getYear()));
            doc.open();
            String school = s.getSchoolName() != null ? s.getSchoolName() : settings.get().siteName();
            Paragraph sch = new Paragraph(school.toUpperCase(Locale.ROOT), new Font(Font.HELVETICA, 11, Font.BOLD, INK));
            sch.setAlignment(Element.ALIGN_CENTER);
            doc.add(sch);
            Paragraph t = new Paragraph("SCHEME OF WORK", title);
            t.setAlignment(Element.ALIGN_CENTER);
            t.setSpacingAfter(8);
            doc.add(t);
            PdfPTable info = new PdfPTable(new float[]{1, 2, 1, 2, 1, 2});
            info.setWidthPercentage(100);
            kv(info, "Subject", s.getSubject(), label, body);
            kv(info, "Class", join(ClassLevel.labelOf(s.getClassLevel()), s.getClassName()), label, body);
            kv(info, "Teacher", s.getTeacher().getFullName(), label, body);
            kv(info, "Term", String.valueOf(s.getTerm()), label, body);
            kv(info, "Year", String.valueOf(s.getYear()), label, body);
            kv(info, "Weeks", String.valueOf(s.getWeeks().size()), label, body);
            doc.add(info);
            if (s.getAims() != null) {
                Paragraph a = new Paragraph();
                a.setSpacingBefore(6);
                a.add(new Chunk("Aims: ", bold));
                a.add(new Chunk(s.getAims(), body));
                doc.add(a);
            }
            PdfPTable tbl = new PdfPTable(new float[]{0.55f, 0.85f, 1.9f, 1.9f, 1.4f, 1.7f, 1.2f, 1.1f, 1.3f});
            tbl.setWidthPercentage(100);
            tbl.setSpacingBefore(8);
            tbl.setHeaderRows(1);
            for (String head : List.of("Week", "Week ending", "Topic & content", "Objectives", "Competences / skills", "Methods & activities",
                    "Media", "References", "Evaluation")) tbl.addCell(cell(new Phrase(head, label), SHADE));
            for (SchemeWeek x : s.getWeeks()) {
                tbl.addCell(cell(new Phrase(String.valueOf(x.getWeekNo()), bold), null));
                tbl.addCell(cell(new Phrase(x.getWeekEnding() == null ? "" : DateTimeFormatter.ofPattern("d MMM yy", Locale.UK).format(x.getWeekEnding()), body), null));
                PdfPCell topic = cell(new Phrase(), null);
                topic.addElement(new Paragraph(x.getTopic(), bold));
                if (x.getContent() != null) topic.addElement(new Paragraph(x.getContent(), body));
                tbl.addCell(topic);
                for (String v : new String[]{x.getObjectives(), x.getCompetences(), x.getMethods(), x.getMedia(), x.getReferences(), x.getEvaluation()}) {
                    tbl.addCell(cell(new Phrase(nz(v), body), null));
                }
            }
            if (s.getWeeks().isEmpty()) { PdfPCell e = cell(new Phrase("No weeks added yet.", body), null); e.setColspan(9); tbl.addCell(e); }
            doc.add(tbl);
            Paragraph sig = new Paragraph("\nHead of department: ______________________      Date: ____________      Signature: ______________________", body);
            doc.add(sig);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the scheme of work PDF", e);
        }
    }

    // ------------------------------------------------------------------ helpers
    private Color brand() {
        try { return settings.get().primaryAwt(); } catch (RuntimeException e) { return new Color(0x5b, 0x4c, 0xf0); }
    }

    private static void section(Document doc, String head, String lead, String text, boolean list, Font h, Font body, Font small) throws Exception {
        if (text == null || text.isBlank()) return;
        Paragraph p = new Paragraph(head, h);
        p.setSpacingBefore(8);
        doc.add(p);
        if (lead != null) doc.add(new Paragraph(lead, small));
        if (list) {
            String[] lines = text.split("\\r?\\n");
            com.lowagie.text.List l = new com.lowagie.text.List(false, 12);
            l.setListSymbol(new Chunk("•  ", body));
            for (String line : lines) {
                String v = line.replaceFirst("^\\s*([-•*]|\\d+[.)])\\s*", "").trim();
                if (!v.isEmpty()) l.add(new com.lowagie.text.ListItem(v, body));
            }
            doc.add(l);
        } else {
            doc.add(new Paragraph(text, body));
        }
    }

    private static void kv(PdfPTable t, String k, String v, Font label, Font body) {
        t.addCell(cell(new Phrase(k, label), SHADE));
        t.addCell(cell(new Phrase(nz(v), body), null));
    }

    private static PdfPCell cell(Phrase content, Color bg) {
        PdfPCell c = new PdfPCell(content);
        c.setPadding(5);
        c.setBorderColor(LINE);
        c.setBorderWidth(0.6f);
        if (bg != null) c.setBackgroundColor(bg);
        return c;
    }

    private static PdfPCell blankCell(float height) {
        PdfPCell c = cell(new Phrase(" "), null);
        c.setMinimumHeight(height);
        return c;
    }

    private static PdfPageEventHelper footer(Font small, String text) {
        return new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter writer, Document document) {
                Rectangle page = document.getPageSize();
                ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase(text, small), document.left(), 22, 0);
                ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_RIGHT, new Phrase("Page " + writer.getPageNumber(), small),
                        page.getWidth() - document.rightMargin(), 22, 0);
            }
        };
    }

    private static String join(String a, String b) {
        if (a == null || a.isBlank()) return b == null ? "" : b;
        return b == null || b.isBlank() ? a : a + " " + b;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
