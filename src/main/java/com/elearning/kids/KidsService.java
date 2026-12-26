package com.elearning.kids;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.course.entity.EducationLevel;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

/** Stars and levels that keep young learners motivated, plus each learner's education stage (ECD … tertiary). */
@Service
public class KidsService {
    /** Stars needed for each level, with a friendly name and emoji. */
    private static final int[] THRESHOLDS = {0, 25, 75, 150, 300, 600, 1000};
    private static final String[] LEVELS = {"Seedling 🌱", "Sprout 🌿", "Explorer 🧭", "Star ⭐", "Superstar 🌟", "Champion 🏆", "Legend 👑"};
    private static final int DAILY_CAP = 300;

    private final JdbcTemplate jdbc;
    private final UserRepository users;

    public KidsService(JdbcTemplate jdbc, UserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public record Badge(String name, int stars, boolean earned) {
    }

    public record Stars(int total, int today, String level, int levelIndex, Integer nextAt, int earnedNow, List<Badge> badges) {
    }

    public record LearningProfile(String educationLevel, boolean kidsMode) {
    }

    /** Adds stars (capped per day so games cannot be farmed endlessly). Returns how many were actually added. */
    @Transactional
    public int award(Long userId, int stars, String reason) {
        if (stars <= 0) return 0;
        Integer today = jdbc.queryForObject("SELECT COALESCE(SUM(stars), 0) FROM learner_stars WHERE user_id = ? AND created_at >= ?",
                Integer.class, userId, LocalDate.now().atStartOfDay());
        int room = Math.max(0, DAILY_CAP - (today == null ? 0 : today));
        int add = Math.min(stars, room);
        if (add > 0) jdbc.update("INSERT INTO learner_stars (user_id, stars, reason) VALUES (?, ?, ?)", userId, add,
                reason == null ? "game" : reason.substring(0, Math.min(60, reason.length())));
        return add;
    }

    @Transactional
    public Stars awardFromGame(String email, int stars, String game) {
        if (stars < 1 || stars > 5) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "1 to 5 stars per game");
        User u = user(email);
        int added = award(u.getId(), stars, "game:" + (game == null ? "play" : game.replaceAll("[^a-z0-9-]", "")));
        return stars(u.getId(), added);
    }

    @Transactional(readOnly = true)
    public Stars me(String email) {
        return stars(user(email).getId(), 0);
    }

    public Stars stars(Long userId, int earnedNow) {
        Integer total = jdbc.queryForObject("SELECT COALESCE(SUM(stars), 0) FROM learner_stars WHERE user_id = ?", Integer.class, userId);
        Integer today = jdbc.queryForObject("SELECT COALESCE(SUM(stars), 0) FROM learner_stars WHERE user_id = ? AND created_at >= ?",
                Integer.class, userId, LocalDate.now().atStartOfDay());
        int t = total == null ? 0 : total;
        int idx = 0;
        for (int i = 0; i < THRESHOLDS.length; i++) if (t >= THRESHOLDS[i]) idx = i;
        List<Badge> badges = new ArrayList<>();
        for (int i = 1; i < THRESHOLDS.length; i++) badges.add(new Badge(LEVELS[i], THRESHOLDS[i], t >= THRESHOLDS[i]));
        return new Stars(t, today == null ? 0 : today, LEVELS[idx], idx, idx + 1 < THRESHOLDS.length ? THRESHOLDS[idx + 1] : null, earnedNow, badges);
    }

    @Transactional(readOnly = true)
    public LearningProfile profile(String email) {
        String level = user(email).getEducationLevel();
        return new LearningProfile(level, isKids(level));
    }

    @Transactional
    public LearningProfile setProfile(String email, String level) {
        String v = level == null || level.isBlank() ? null : level.trim().toUpperCase(Locale.ROOT);
        if (v != null && Arrays.stream(EducationLevel.values()).noneMatch(e -> e.name().equals(v))
                && Arrays.stream(com.elearning.course.entity.ClassLevel.values()).noneMatch(e -> e.name().equals(v))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown education level");
        }
        User u = user(email);
        u.setEducationLevel(v);
        return new LearningProfile(v, isKids(v));
    }

    static boolean isKids(String level) {
        return level != null && (level.equals("ECD") || level.equals("PRIMARY_LOWER") || level.startsWith("ECD_")
                || level.equals("GRADE_1") || level.equals("GRADE_2") || level.equals("GRADE_3"));
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
