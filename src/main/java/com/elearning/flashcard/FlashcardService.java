package com.elearning.flashcard;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.kids.KidsService;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * Flashcards with spaced repetition (Leitner boxes): cards you know come back less and less often, cards you miss come
 * back soon. Teachers make decks for their courses; every learner can also make their own decks.
 */
@Service
@RequiredArgsConstructor
public class FlashcardService {
    /** How long until a card in each box is shown again. */
    private static final Duration[] INTERVALS = {Duration.ofMinutes(10), Duration.ofDays(1), Duration.ofDays(3), Duration.ofDays(7),
            Duration.ofDays(16), Duration.ofDays(35)};
    private static final int MAX_CARDS = 1000;

    private final DeckRepository decks;
    private final CardRepository cards;
    private final ReviewRepository reviews;
    private final CourseService courseService;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final StorageService storage;
    private final KidsService kids;
    private final JdbcTemplate jdbc;

    public enum Rating { AGAIN, HARD, GOOD, EASY }

    public record DeckRequest(@NotBlank @Size(max = 150) String title, @Size(max = 1000) String description, Long courseId,
                              @Size(max = 30) String educationLevel, @Size(max = 20) String language, Boolean kidFriendly, Boolean published) {
    }

    public record CardRequest(@NotBlank @Size(max = 1000) String front, @NotBlank @Size(max = 2000) String back) {
    }

    public record DeckView(Long id, String title, String description, Long courseId, String courseTitle, Long ownerId, String ownerName,
                           String educationLevel, String language, boolean kidFriendly, boolean published, int cards, int due, int fresh,
                           int mastered, boolean canEdit, String coverUrl) {
    }

    public record CardView(Long id, String front, String back, String imageUrl, int sortOrder, Integer box) {
    }

    public record DeckDetail(DeckView deck, List<CardView> cards) {
    }

    public record ReviewResult(Long cardId, int box, LocalDateTime dueAt, int starsEarned) {
    }

    // ------------------------------------------------------------------ decks
    @Transactional(readOnly = true)
    public List<DeckView> mine(String email, boolean teachingOnly) {
        User me = user(email);
        List<Long> teaching = jdbc.queryForList("SELECT id FROM courses WHERE instructor_id = ?", Long.class, me.getId());
        List<Long> learning = teachingOnly ? List.of() : enrollments.findMyLearning(email).stream().map(e -> e.getCourse().getId()).distinct().toList();
        Map<Long, Deck> all = new LinkedHashMap<>();
        if (!teachingOnly) decks.personal(me.getId()).forEach(d -> all.put(d.getId(), d));
        List<Long> courseIds = new ArrayList<>(teaching);
        learning.stream().filter(id -> !courseIds.contains(id)).forEach(courseIds::add);
        if (!courseIds.isEmpty()) {
            for (Deck d : decks.forCourses(courseIds)) {
                boolean teaches = teaching.contains(d.getCourse().getId());
                if (teaches || d.isPublished()) all.put(d.getId(), d);
            }
        }
        return views(new ArrayList<>(all.values()), me, Set.copyOf(teaching));
    }

    @Transactional(readOnly = true)
    public DeckDetail get(Long deckId, String email) {
        User me = user(email);
        Deck d = find(deckId);
        requireStudy(d, me, email);
        List<Card> list = cards.forDeck(deckId);
        Map<Long, Review> mine = reviewsFor(me.getId(), list);
        DeckView view = views(List.of(d), me, canEdit(d, me, email) && d.getCourse() != null ? Set.of(d.getCourse().getId()) : Set.of()).get(0);
        return new DeckDetail(view, list.stream().map(c -> card(c, mine.get(c.getId()))).toList());
    }

    @Transactional
    public DeckView create(String email, DeckRequest r) {
        User me = user(email);
        Deck d = new Deck();
        d.setOwner(me);
        if (r.courseId() != null) d.setCourse(courseService.requireManageable(r.courseId(), email));
        apply(d, r);
        decks.save(d);
        return views(List.of(d), me, d.getCourse() == null ? Set.of() : Set.of(d.getCourse().getId())).get(0);
    }

    @Transactional
    public DeckView update(Long id, String email, DeckRequest r) {
        User me = user(email);
        Deck d = find(id);
        requireEdit(d, me, email);
        apply(d, r);
        return views(List.of(d), me, d.getCourse() == null ? Set.of() : Set.of(d.getCourse().getId())).get(0);
    }

    @Transactional
    public void delete(Long id, String email) {
        User me = user(email);
        Deck d = find(id);
        requireEdit(d, me, email);
        List<Card> list = cards.forDeck(id);
        List<String> images = list.stream().map(Card::getImageKey).filter(k -> k != null).toList();
        cards.deleteAll(list);
        cards.flush();
        decks.delete(d);
        TransactionUtils.afterCommit(() -> images.forEach(storage::delete));
    }

    // ------------------------------------------------------------------ cards
    @Transactional
    public CardView addCard(Long deckId, String email, CardRequest r) {
        Deck d = editable(deckId, email);
        if (cards.countByDeckId(deckId) >= MAX_CARDS) throw new ResponseStatusException(HttpStatus.CONFLICT, "A deck can hold at most " + MAX_CARDS + " cards");
        Card c = new Card();
        c.setDeck(d);
        c.setFront(r.front().trim());
        c.setBack(r.back().trim());
        c.setSortOrder((int) cards.countByDeckId(deckId));
        cards.save(c);
        return card(c, null);
    }

    /** Paste from Excel or Word: one card per line, front and back separated by a tab, ";" or " = ". */
    @Transactional
    public List<CardView> importText(Long deckId, String email, String text) {
        Deck d = editable(deckId, email);
        if (text == null || text.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing to import");
        int start = (int) cards.countByDeckId(deckId);
        List<Card> made = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            String[] parts = line.contains("\t") ? line.split("\t", 2) : line.contains(";") ? line.split(";", 2) : line.split("\\s=\\s", 2);
            if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) continue;
            Card c = new Card();
            c.setDeck(d);
            c.setFront(clip(parts[0].strip(), 1000));
            c.setBack(clip(parts[1].strip(), 2000));
            c.setSortOrder(start + made.size());
            made.add(c);
        }
        if (made.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No cards found. Put the front and back on one line, separated by a tab, ; or =");
        if (start + made.size() > MAX_CARDS) throw new ResponseStatusException(HttpStatus.CONFLICT, "A deck can hold at most " + MAX_CARDS + " cards");
        cards.saveAll(made);
        return made.stream().map(c -> card(c, null)).toList();
    }

    @Transactional
    public CardView updateCard(Long cardId, String email, CardRequest r) {
        Card c = findCard(cardId);
        editable(c.getDeck().getId(), email);
        c.setFront(r.front().trim());
        c.setBack(r.back().trim());
        return card(c, null);
    }

    @Transactional
    public void deleteCard(Long cardId, String email) {
        Card c = findCard(cardId);
        editable(c.getDeck().getId(), email);
        String img = c.getImageKey();
        cards.delete(c);
        if (img != null) TransactionUtils.afterCommit(() -> storage.delete(img));
    }

    @Transactional
    public CardView setImage(Long cardId, String email, MultipartFile file) {
        Card c = findCard(cardId);
        editable(c.getDeck().getId(), email);
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The image is empty");
        if (file.getSize() > 5L * 1024 * 1024) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Images can be at most 5 MB");
        String old = c.getImageKey();
        c.setImageKey(storage.store("flashcards/" + c.getDeck().getId(), file, FileKind.IMAGE));
        if (old != null) TransactionUtils.afterCommit(() -> storage.delete(old));
        return card(c, null);
    }

    @Transactional
    public CardView removeImage(Long cardId, String email) {
        Card c = findCard(cardId);
        editable(c.getDeck().getId(), email);
        String old = c.getImageKey();
        c.setImageKey(null);
        if (old != null) TransactionUtils.afterCommit(() -> storage.delete(old));
        return card(c, null);
    }

    // ------------------------------------------------------------------ studying
    /** Cards to study now: those due again first, then new ones. */
    @Transactional(readOnly = true)
    public List<CardView> study(Long deckId, String email, int limit, boolean all) {
        User me = user(email);
        Deck d = find(deckId);
        requireStudy(d, me, email);
        List<Card> list = cards.forDeck(deckId);
        Map<Long, Review> mine = reviewsFor(me.getId(), list);
        LocalDateTime now = LocalDateTime.now();
        if (all) return list.stream().limit(Math.max(1, limit)).map(c -> card(c, mine.get(c.getId()))).toList();
        List<CardView> due = list.stream().filter(c -> mine.containsKey(c.getId()) && !mine.get(c.getId()).getDueAt().isAfter(now))
                .sorted((a, b) -> mine.get(a.getId()).getDueAt().compareTo(mine.get(b.getId()).getDueAt()))
                .map(c -> card(c, mine.get(c.getId()))).toList();
        List<CardView> out = new ArrayList<>(due);
        list.stream().filter(c -> !mine.containsKey(c.getId())).map(c -> card(c, null)).forEach(out::add);
        return out.subList(0, Math.min(out.size(), Math.max(1, limit)));
    }

    @Transactional
    public ReviewResult review(Long cardId, String email, Rating rating) {
        User me = user(email);
        Card c = findCard(cardId);
        requireStudy(c.getDeck(), me, email);
        LocalDateTime now = LocalDateTime.now();
        Review r = reviews.findByUserIdAndCardId(me.getId(), cardId).orElseGet(() -> {
            Review n = new Review();
            n.setUserId(me.getId());
            n.setCardId(cardId);
            return n;
        });
        int box = r.getBox();
        LocalDateTime due;
        switch (rating) {
            case AGAIN -> { box = 0; r.setLapses(r.getLapses() + 1); due = now.plusMinutes(1); }
            case HARD -> due = now.plus(INTERVALS[box].dividedBy(2).compareTo(Duration.ofMinutes(5)) < 0 ? Duration.ofMinutes(5) : INTERVALS[box].dividedBy(2));
            case GOOD -> { box = Math.min(box + 1, 5); due = now.plus(INTERVALS[box]); }
            default -> { box = Math.min(box + 2, 5); due = now.plus(INTERVALS[box]); }
        }
        r.setBox(box);
        r.setReps(r.getReps() + 1);
        r.setDueAt(due);
        r.setReviewedAt(now);
        reviews.save(r);
        int stars = rating == Rating.GOOD || rating == Rating.EASY ? kids.award(me.getId(), 1, "flashcard") : 0;
        return new ReviewResult(cardId, box, due, stars);
    }

    // ------------------------------------------------------------------ helpers
    private void apply(Deck d, DeckRequest r) {
        d.setTitle(r.title().trim());
        d.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().trim());
        d.setEducationLevel(r.educationLevel() == null || r.educationLevel().isBlank() ? null : r.educationLevel().trim().toUpperCase(Locale.ROOT));
        d.setLanguage(r.language() == null || r.language().isBlank() ? "en-GB" : r.language().trim());
        d.setKidFriendly(Boolean.TRUE.equals(r.kidFriendly()));
        d.setPublished(r.published() == null || r.published());
    }

    private boolean canEdit(Deck d, User me, String email) {
        if (d.getCourse() == null) return d.getOwner().getId().equals(me.getId());
        return courseService.canManage(d.getCourse(), email);
    }

    private void requireEdit(Deck d, User me, String email) {
        if (!canEdit(d, me, email)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot change this deck");
    }

    private void requireStudy(Deck d, User me, String email) {
        if (canEdit(d, me, email)) return;
        Course c = d.getCourse();
        if (c != null && d.isPublished() && enrollments.findActiveByUserEmailAndCourseId(email, c.getId()).isPresent()) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to study this deck");
    }

    private Deck editable(Long deckId, String email) {
        User me = user(email);
        Deck d = find(deckId);
        requireEdit(d, me, email);
        return d;
    }

    private List<DeckView> views(List<Deck> list, User me, Set<Long> teaching) {
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(Deck::getId).toList();
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        Map<Long, int[]> stats = new HashMap<>();
        jdbc.query("SELECT deck_id, COUNT(*) FROM flashcards WHERE deck_id IN (" + in + ") GROUP BY deck_id",
                rs -> { stats.computeIfAbsent(rs.getLong(1), k -> new int[4])[0] = rs.getInt(2); });
        jdbc.query("SELECT c.deck_id, COUNT(*), SUM(CASE WHEN r.due_at <= NOW(6) THEN 1 ELSE 0 END), SUM(CASE WHEN r.box >= 4 THEN 1 ELSE 0 END) "
                + "FROM flashcard_reviews r JOIN flashcards c ON c.id = r.card_id WHERE r.user_id = ? AND c.deck_id IN (" + in + ") GROUP BY c.deck_id",
                rs -> { int[] s = stats.computeIfAbsent(rs.getLong(1), k -> new int[4]); s[1] = rs.getInt(2); s[2] = rs.getInt(3); s[3] = rs.getInt(4); }, me.getId());
        Map<Long, String> covers = new HashMap<>();
        jdbc.query("SELECT deck_id, MIN(image_key) FROM flashcards WHERE image_key IS NOT NULL AND deck_id IN (" + in + ") GROUP BY deck_id",
                rs -> { covers.put(rs.getLong(1), rs.getString(2)); });
        List<DeckView> out = new ArrayList<>();
        for (Deck d : list) {
            int[] s = stats.getOrDefault(d.getId(), new int[4]);
            boolean edit = d.getCourse() == null ? d.getOwner().getId().equals(me.getId()) : teaching.contains(d.getCourse().getId())
                    || d.getOwner().getId().equals(me.getId());
            Course c = d.getCourse();
            out.add(new DeckView(d.getId(), d.getTitle(), d.getDescription(), c == null ? null : c.getId(), c == null ? null : c.getTitle(),
                    d.getOwner().getId(), d.getOwner().getFullName(), d.getEducationLevel(), d.getLanguage(), d.isKidFriendly(), d.isPublished(),
                    s[0], s[2], Math.max(0, s[0] - s[1]), s[3], edit, covers.containsKey(d.getId()) ? storage.publicUrl(covers.get(d.getId())) : null));
        }
        return out;
    }

    private Map<Long, Review> reviewsFor(Long userId, List<Card> list) {
        if (list.isEmpty()) return Map.of();
        return reviews.findByUserIdAndCardIdIn(userId, list.stream().map(Card::getId).toList()).stream()
                .collect(Collectors.toMap(Review::getCardId, Function.identity()));
    }

    private CardView card(Card c, Review r) {
        return new CardView(c.getId(), c.getFront(), c.getBack(), c.getImageKey() == null ? null : storage.publicUrl(c.getImageKey()),
                c.getSortOrder(), r == null ? null : r.getBox());
    }

    private Deck find(Long id) {
        return decks.findById(id).orElseThrow(() -> new ResourceNotFoundException("Deck not found"));
    }

    private Card findCard(Long id) {
        return cards.findById(id).orElseThrow(() -> new ResourceNotFoundException("Card not found"));
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
