package com.elearning.qa.controller;

import com.elearning.common.util.Paging;
import com.elearning.qa.service.QaService;
import com.elearning.qa.service.QaService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class QaController {
    private final QaService qa;

    /** ?lessonId= narrows to one lesson; ?filter=all|unanswered|mine; ?q= searches title and text. */
    @GetMapping("/courses/{courseId}/qa")
    public Page<QuestionSummary> list(@PathVariable Long courseId, Authentication auth,
                                      @RequestParam(required = false) Long lessonId,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "all") String filter,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        return qa.list(courseId, auth.getName(), lessonId, q, filter, Paging.of(page, size));
    }

    @PostMapping("/courses/{courseId}/qa")
    public ResponseEntity<QuestionSummary> ask(@PathVariable Long courseId, Authentication auth,
                                               @Valid @RequestBody AskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(qa.ask(courseId, auth.getName(), request));
    }

    @GetMapping("/qa/questions/{id}")
    public QuestionDetail get(@PathVariable Long id, Authentication auth) {
        return qa.get(id, auth.getName());
    }

    @PostMapping("/qa/questions/{id}/answers")
    public ResponseEntity<AnswerView> answer(@PathVariable Long id, Authentication auth, @Valid @RequestBody AnswerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(qa.answer(id, auth.getName(), request));
    }

    @PutMapping("/qa/questions/{id}/resolved")
    public QuestionSummary resolve(@PathVariable Long id, Authentication auth, @RequestBody ResolveRequest request) {
        return qa.resolve(id, auth.getName(), request.resolved());
    }

    @DeleteMapping("/qa/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable Long id, Authentication auth) {
        qa.deleteQuestion(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/qa/answers/{id}")
    public ResponseEntity<Void> deleteAnswer(@PathVariable Long id, Authentication auth) {
        qa.deleteAnswer(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    // ---------- instructor inbox ----------

    @GetMapping("/instructor/qa")
    @PreAuthorize("hasAnyAuthority('courses.view_own','courses.manage_all')")
    public Page<QuestionSummary> inbox(Authentication auth, @RequestParam(required = false) Long courseId,
                                       @RequestParam(defaultValue = "false") boolean unanswered,
                                       @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return qa.inbox(auth.getName(), courseId, unanswered, q, Paging.of(page, size));
    }

    @GetMapping("/instructor/qa/count")
    @PreAuthorize("hasAnyAuthority('courses.view_own','courses.manage_all')")
    public InboxCount inboxCount(Authentication auth) {
        return qa.inboxCount(auth.getName());
    }
}
