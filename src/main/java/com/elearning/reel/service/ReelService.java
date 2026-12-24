package com.elearning.reel.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.reel.entity.Reel;
import com.elearning.reel.entity.ReelLike;
import com.elearning.reel.repository.ReelLikeRepository;
import com.elearning.reel.repository.ReelRepository;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/** Short vertical learning videos with likes and views, optionally linked to a course. */
@Service
@RequiredArgsConstructor
public class ReelService {
    private static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final int MAX_SECONDS = 180;

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final ReelRepository reelRepository;
    private final ReelLikeRepository likeRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;
    private final StorageService storageService;

    public record Author(Long id, String fullName, String avatarUrl) {
    }

    public record CourseLink(Long id, String title, String thumbnailUrl) {
    }

    public record ReelResponse(Long id, String caption, String videoUrl, int durationSeconds, long views, long likes,
                               boolean likedByMe, Author author, CourseLink course, LocalDateTime createdAt) {
    }

    public record LikeResult(boolean liked, long likes) {
    }

    /** Newest first; courseId narrows to one course's reels. */
    @Transactional(readOnly = true)
    public Page<ReelResponse> feed(Long courseId, String emailOrNull, Pageable pageable) {
        Page<Reel> page = courseId == null ? reelRepository.findAllByOrderByCreatedAtDesc(pageable)
                : reelRepository.findByCourseIdOrderByCreatedAtDesc(courseId, pageable);
        return map(page, emailOrNull);
    }

    @Transactional(readOnly = true)
    public Page<ReelResponse> mine(String email, Pageable pageable) {
        return map(reelRepository.findByAuthorIdOrderByCreatedAtDesc(user(email).getId(), pageable), email);
    }

    @Transactional
    public ReelResponse create(String email, MultipartFile file, String caption, Long courseId, Integer durationSeconds) {
        User author = user(email);
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Reels must be 100MB or smaller");
        if (durationSeconds != null && durationSeconds > MAX_SECONDS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reels can be at most " + MAX_SECONDS / 60 + " minutes");
        }
        Course course = null;
        if (courseId != null) {
            course = courseService.find(courseId);
            if (!courseService.canManage(course, email)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only link your own courses");
            }
        }
        Reel r = new Reel();
        r.setAuthor(author);
        r.setCourse(course);
        r.setCaption(caption == null || caption.isBlank() ? null : caption.trim().substring(0, Math.min(500, caption.trim().length())));
        r.setVideoKey(storageService.store("reels/" + author.getId(), file, FileKind.VIDEO));
        r.setDurationSeconds(durationSeconds == null ? 0 : durationSeconds);
        ReelResponse out = toResponse(reelRepository.save(r), Set.of());
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.ReelPosted, out.id(), null, out);
        return out;
    }

    @Transactional
    public void delete(Long id, String email) {
        Reel r = find(id);
        if (!r.getAuthor().getEmail().equals(email) && !CurrentUser.hasAuthority(PermissionNames.COURSES_MANAGE_ALL)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your reel");
        }
        String key = r.getVideoKey();
        reelRepository.delete(r);
        TransactionUtils.afterCommit(() -> storageService.delete(key));
    }

    @Transactional
    public LikeResult toggleLike(Long id, String email) {
        Reel r = find(id);
        ReelLike.Key key = new ReelLike.Key(r.getId(), user(email).getId());
        boolean liked;
        if (likeRepository.existsById(key)) {
            likeRepository.deleteById(key);
            reelRepository.addLikes(r.getId(), -1);
            liked = false;
        } else {
            likeRepository.save(new ReelLike(key.reelId(), key.userId()));
            reelRepository.addLikes(r.getId(), 1);
            liked = true;
        }
        return new LikeResult(liked, Math.max(0, r.getLikes() + (liked ? 1 : -1)));
    }

    @Transactional
    public void view(Long id) {
        reelRepository.incrementViews(id);
    }

    private Page<ReelResponse> map(Page<Reel> page, String emailOrNull) {
        Set<Long> liked = new HashSet<>();
        if (emailOrNull != null && !page.isEmpty()) {
            userRepository.findByEmail(emailOrNull).ifPresent(u ->
                    liked.addAll(likeRepository.likedAmong(u.getId(), page.getContent().stream().map(Reel::getId).toList())));
        }
        return page.map(r -> toResponse(r, liked));
    }

    private ReelResponse toResponse(Reel r, Set<Long> liked) {
        User a = r.getAuthor();
        Course c = r.getCourse();
        return new ReelResponse(r.getId(), r.getCaption(), storageService.privateUrl(r.getVideoKey()), r.getDurationSeconds(),
                r.getViews(), r.getLikes(), liked.contains(r.getId()),
                new Author(a.getId(), a.getFullName(), storageService.publicUrl(a.getAvatarKey())),
                c == null ? null : new CourseLink(c.getId(), c.getTitle(), storageService.publicUrl(c.getThumbnailKey())),
                r.getCreatedAt());
    }

    private Reel find(Long id) {
        return reelRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Reel not found"));
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
