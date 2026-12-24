package com.elearning.assessment.service;

import com.elearning.assessment.dto.AssessmentDtos.*;
import com.elearning.assessment.entity.*;
import com.elearning.assessment.repository.AttemptRepository;
import com.elearning.assessment.repository.QuestionRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Excel/CSV for assessments: question import (+ template) and formatted marks export.
 * Columns: Question | Type | Points | Option A..F | Correct (e.g. "B" or "A,C" or TRUE) | Explanation
 */
@Service
@RequiredArgsConstructor
public class AssessmentSpreadsheets {
    private static final String[] HEADERS = {"Question", "Type", "Points", "Option A", "Option B", "Option C", "Option D",
            "Option E", "Option F", "Correct", "Explanation"};
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AssessmentService assessmentService;
    private final QuestionRepository questionRepository;
    private final AttemptRepository attemptRepository;

    // ---------- import ----------

    /** All-or-nothing: if any row is invalid nothing is imported and every problem is listed. */
    @Transactional
    public ImportResult importQuestions(Long assessmentId, String email, MultipartFile file) {
        Assessment a = assessmentService.requireManaged(assessmentId, email);
        List<List<String>> rows = readRows(file);
        List<ImportError> errors = new ArrayList<>();
        List<QuestionRequest> requests = new ArrayList<>();

        for (int i = 1; i < rows.size(); i++) { // row 0 = headers
            List<String> r = rows.get(i);
            if (r.stream().allMatch(String::isBlank)) continue;
            int rowNo = i + 1;
            try {
                requests.add(toRequest(r));
            } catch (IllegalArgumentException e) {
                errors.add(new ImportError(rowNo, e.getMessage()));
            }
        }
        if (requests.isEmpty() && errors.isEmpty()) errors.add(new ImportError(1, "No questions found below the header row"));
        if (!errors.isEmpty()) return new ImportResult(0, errors);

        int order = questionRepository.maxSortOrder(assessmentId);
        for (QuestionRequest req : requests) {
            Question q = new Question();
            q.setAssessment(a);
            q.setSortOrder(++order);
            assessmentService.applyQuestion(q, req);
            a.getQuestions().add(q);
        }
        return new ImportResult(requests.size(), List.of());
    }

    private QuestionRequest toRequest(List<String> r) {
        String text = cell(r, 0);
        if (text.isBlank()) throw new IllegalArgumentException("Question text is empty");
        if (text.length() > 2000) throw new IllegalArgumentException("Question is longer than 2000 characters");
        QuestionType type;
        try {
            type = cell(r, 1).isBlank() ? QuestionType.SINGLE : QuestionType.valueOf(cell(r, 1).trim().toUpperCase().replace(' ', '_').replace('/', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Type must be SINGLE, MULTIPLE or TRUE_FALSE");
        }
        int points;
        try {
            points = cell(r, 2).isBlank() ? 1 : (int) Double.parseDouble(cell(r, 2));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Points must be a number");
        }
        if (points < 1 || points > 100) throw new IllegalArgumentException("Points must be 1-100");

        List<String> options = new ArrayList<>();
        if (type == QuestionType.TRUE_FALSE) {
            options = List.of("True", "False");
        } else {
            for (int c = 3; c <= 8; c++) if (!cell(r, c).isBlank()) options.add(cell(r, c).trim());
            if (options.size() < 2) throw new IllegalArgumentException("Give at least two options");
        }
        Set<Integer> correct = parseCorrect(cell(r, 9), type, options.size());
        if (type != QuestionType.MULTIPLE && correct.size() > 1) throw new IllegalArgumentException(type + " allows one correct answer");

        List<OptionRequest> opts = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) opts.add(new OptionRequest(options.get(i), correct.contains(i)));
        return new QuestionRequest(text.trim(), type, points, cell(r, 10).isBlank() ? null : cell(r, 10).trim(), opts);
    }

    /** "B", "A,C", "1;3", "TRUE"/"FALSE" -> zero-based option indexes. */
    private static Set<Integer> parseCorrect(String raw, QuestionType type, int optionCount) {
        String v = raw.trim().toUpperCase();
        if (v.isEmpty()) throw new IllegalArgumentException("Correct answer is empty");
        if (type == QuestionType.TRUE_FALSE) {
            if (v.equals("TRUE") || v.equals("T") || v.equals("A")) return Set.of(0);
            if (v.equals("FALSE") || v.equals("F") || v.equals("B")) return Set.of(1);
            throw new IllegalArgumentException("Correct must be TRUE or FALSE");
        }
        Set<Integer> out = new LinkedHashSet<>();
        for (String part : v.split("[,;\\s]+")) {
            if (part.isEmpty()) continue;
            int idx = part.matches("\\d+") ? Integer.parseInt(part) - 1 : part.charAt(0) - 'A';
            if (part.length() > 1 && !part.matches("\\d+")) throw new IllegalArgumentException("Unknown answer '" + part + "'");
            if (idx < 0 || idx >= optionCount) throw new IllegalArgumentException("Answer '" + part + "' has no matching option");
            out.add(idx);
        }
        return out;
    }

    private List<List<String>> readRows(MultipartFile file) {
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("").toLowerCase();
        try (InputStream in = file.getInputStream()) {
            if (name.endsWith(".csv")) return parseCsv(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (!name.endsWith(".xlsx")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload an .xlsx or .csv file");
            try (Workbook wb = WorkbookFactory.create(in)) {
                Sheet sheet = wb.getSheetAt(0);
                DataFormatter fmt = new DataFormatter();
                List<List<String>> rows = new ArrayList<>();
                for (Row row : sheet) {
                    List<String> cells = new ArrayList<>();
                    for (int c = 0; c < HEADERS.length; c++) cells.add(fmt.formatCellValue(row.getCell(c)).trim());
                    rows.add(cells);
                }
                return rows;
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the file");
        }
    }

    /** Minimal RFC-4180 CSV parser (quotes, escaped quotes, commas/newlines inside quotes). */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cell.append(ch);
            } else if (ch == '"') quoted = true;
            else if (ch == ',') { row.add(cell.toString()); cell.setLength(0); }
            else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0); rows.add(row); row = new ArrayList<>();
            } else if (ch != '\uFEFF') cell.append(ch);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private static String cell(List<String> r, int i) {
        return i < r.size() && r.get(i) != null ? r.get(i) : "";
    }

    // ---------- template ----------

    public byte[] template() {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            Sheet s = wb.createSheet("Questions");
            header(s, st, 0, HEADERS);
            Object[][] samples = {
                    {"Which keyword declares a constant in Java?", "SINGLE", 1, "const", "final", "static", "let", "", "", "B", "final makes a variable unassignable."},
                    {"Which are JVM languages?", "MULTIPLE", 2, "Kotlin", "Scala", "Python", "Groovy", "", "", "A,B,D", ""},
                    {"Spring Boot apps can run with an embedded server.", "TRUE_FALSE", 1, "", "", "", "", "", "", "TRUE", "Tomcat is embedded by default."},
            };
            for (int i = 0; i < samples.length; i++) {
                Row row = s.createRow(i + 1);
                for (int c = 0; c < samples[i].length; c++) {
                    Cell cell = row.createCell(c);
                    if (samples[i][c] instanceof Integer n) cell.setCellValue(n); else cell.setCellValue(String.valueOf(samples[i][c]));
                    cell.setCellStyle(st.body);
                }
            }
            s.setColumnWidth(0, 60 * 256);
            for (int c = 1; c < HEADERS.length; c++) s.setColumnWidth(c, (c == 10 ? 40 : 16) * 256);
            s.createFreezePane(0, 1);

            Sheet help = wb.createSheet("How to fill");
            String[] lines = {
                    "One question per row. Keep the header row.",
                    "Type: SINGLE (one correct), MULTIPLE (several correct, all must be picked) or TRUE_FALSE.",
                    "Points: 1-100 (default 1).",
                    "Options: fill Option A to Option F (at least two). Leave them empty for TRUE_FALSE.",
                    "Correct: the letter(s) of the right option(s), e.g. B or A,C. For TRUE_FALSE write TRUE or FALSE.",
                    "Explanation (optional): shown to learners after they submit, if answers are shown.",
                    "You can also save this sheet as CSV (UTF-8) and upload that.",
            };
            for (int i = 0; i < lines.length; i++) help.createRow(i).createCell(0).setCellValue(lines[i]);
            help.setColumnWidth(0, 110 * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- marks export ----------

    @Transactional(readOnly = true)
    public byte[] exportResults(Long assessmentId, String email) {
        Assessment a = assessmentService.requireManaged(assessmentId, email);
        List<Attempt> finished = attemptRepository.findFinished(assessmentId);
        List<ResultRow> rows = assessmentService.rows(finished);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);

            // --- Summary (one row per learner, best attempt)
            Sheet s = wb.createSheet("Marks");
            String[] cols = {"#", "Learner", "Email", "Attempts", "Best score", "Max points", "Best %", "Result", "Last submitted"};
            Row t = s.createRow(0);
            t.createCell(0).setCellValue(a.getCourse().getTitle() + " — " + a.getTitle());
            t.getCell(0).setCellStyle(st.title);
            s.addMergedRegion(new CellRangeAddress(0, 0, 0, cols.length - 1));
            Row meta = s.createRow(1);
            meta.createCell(0).setCellValue((a.getType() == AssessmentType.EXAM ? "Final exam" : "Quiz") + " · pass mark "
                    + a.getPassMarkPercent() + "% · " + rows.size() + " learner(s) · passed "
                    + rows.stream().filter(ResultRow::passed).count() + " · exported " + LocalDateTime.now().format(DT));
            meta.getCell(0).setCellStyle(st.meta);
            s.addMergedRegion(new CellRangeAddress(1, 1, 0, cols.length - 1));
            header(s, st, 3, cols);

            int r = 4;
            for (ResultRow row : rows) {
                Row x = s.createRow(r);
                num(x, 0, r - 3, st.body);
                str(x, 1, row.fullName(), st.body);
                str(x, 2, row.email(), st.body);
                num(x, 3, row.attempts(), st.center);
                num(x, 4, row.bestScore(), st.center);
                num(x, 5, row.maxPoints(), st.center);
                Cell pct = x.createCell(6);
                pct.setCellValue(row.bestPercent() / 100.0);
                pct.setCellStyle(st.percent);
                str(x, 7, row.passed() ? "PASS" : "FAIL", row.passed() ? st.pass : st.fail);
                str(x, 8, row.lastSubmittedAt() == null ? "" : row.lastSubmittedAt().format(DT), st.center);
                r++;
            }
            if (!rows.isEmpty()) {
                Row avg = s.createRow(r + 1);
                str(avg, 5, "Average", st.headerLeft);
                Cell f = avg.createCell(6);
                f.setCellFormula("AVERAGE(G5:G" + r + ")");
                f.setCellStyle(st.percentBold);
                s.setAutoFilter(new CellRangeAddress(3, r - 1, 0, cols.length - 1));
            }
            s.createFreezePane(0, 4);
            int[] widths = {6, 28, 32, 10, 12, 12, 10, 10, 18};
            for (int i = 0; i < widths.length; i++) s.setColumnWidth(i, widths[i] * 256);

            // --- Every attempt
            Sheet all = wb.createSheet("All attempts");
            String[] ac = {"Learner", "Email", "Started", "Submitted", "Status", "Score", "Max", "%", "Result"};
            header(all, st, 0, ac);
            int i = 1;
            for (Attempt at : finished) {
                Row x = all.createRow(i++);
                str(x, 0, at.getUser().getFullName(), st.body);
                str(x, 1, at.getUser().getEmail(), st.body);
                str(x, 2, at.getStartedAt().format(DT), st.center);
                str(x, 3, at.getSubmittedAt() == null ? "" : at.getSubmittedAt().format(DT), st.center);
                str(x, 4, at.getStatus().name(), st.center);
                num(x, 5, at.getScorePoints(), st.center);
                num(x, 6, at.getMaxPoints(), st.center);
                Cell pct = x.createCell(7);
                pct.setCellValue(at.getPercent() / 100.0);
                pct.setCellStyle(st.percent);
                str(x, 8, at.isPassed() ? "PASS" : "FAIL", at.isPassed() ? st.pass : st.fail);
            }
            all.createFreezePane(0, 1);
            int[] aw = {28, 32, 18, 18, 12, 8, 8, 8, 10};
            for (int k = 0; k < aw.length; k++) all.setColumnWidth(k, aw[k] * 256);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- styling helpers ----------

    private static void header(Sheet s, Styles st, int rowIndex, String[] titles) {
        Row h = s.createRow(rowIndex);
        h.setHeightInPoints(22);
        for (int c = 0; c < titles.length; c++) {
            Cell cell = h.createCell(c);
            cell.setCellValue(titles[c]);
            cell.setCellStyle(st.header);
        }
    }

    private static void str(Row r, int c, String v, CellStyle style) {
        Cell cell = r.createCell(c);
        cell.setCellValue(v);
        cell.setCellStyle(style);
    }

    private static void num(Row r, int c, double v, CellStyle style) {
        Cell cell = r.createCell(c);
        cell.setCellValue(v);
        cell.setCellStyle(style);
    }

    /** Brand colours: indigo header, green/red results, thin borders. */
    private static final class Styles {
        final CellStyle header, headerLeft, title, meta, body, center, percent, percentBold, pass, fail;

        Styles(XSSFWorkbook wb) {
            Font white = wb.createFont();
            white.setBold(true);
            white.setColor(IndexedColors.WHITE.getIndex());
            Font bold = wb.createFont();
            bold.setBold(true);
            Font big = wb.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 15);
            Font grey = wb.createFont();
            grey.setItalic(true);
            grey.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

            header = bordered(wb);
            header.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setFont(white);
            header.setAlignment(HorizontalAlignment.CENTER);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            headerLeft = wb.createCellStyle();
            headerLeft.setFont(bold);
            headerLeft.setAlignment(HorizontalAlignment.RIGHT);
            title = wb.createCellStyle();
            title.setFont(big);
            meta = wb.createCellStyle();
            meta.setFont(grey);
            body = bordered(wb);
            center = bordered(wb);
            center.setAlignment(HorizontalAlignment.CENTER);
            short pctFmt = wb.createDataFormat().getFormat("0%");
            percent = bordered(wb);
            percent.setDataFormat(pctFmt);
            percent.setAlignment(HorizontalAlignment.CENTER);
            percentBold = wb.createCellStyle();
            percentBold.setDataFormat(pctFmt);
            percentBold.setFont(bold);
            percentBold.setAlignment(HorizontalAlignment.CENTER);
            pass = result(wb, IndexedColors.LIGHT_GREEN, bold);
            fail = result(wb, IndexedColors.ROSE, bold);
        }

        private static CellStyle result(XSSFWorkbook wb, IndexedColors color, Font font) {
            CellStyle s = bordered(wb);
            s.setFillForegroundColor(color.getIndex());
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            s.setAlignment(HorizontalAlignment.CENTER);
            s.setFont(font);
            return s;
        }

        private static CellStyle bordered(XSSFWorkbook wb) {
            CellStyle s = wb.createCellStyle();
            s.setBorderBottom(BorderStyle.THIN);
            s.setBorderTop(BorderStyle.THIN);
            s.setBorderLeft(BorderStyle.THIN);
            s.setBorderRight(BorderStyle.THIN);
            short grey = IndexedColors.GREY_25_PERCENT.getIndex();
            s.setBottomBorderColor(grey);
            s.setTopBorderColor(grey);
            s.setLeftBorderColor(grey);
            s.setRightBorderColor(grey);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            return s;
        }
    }
}
