package com.elearning.flashcard;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/flashcards")
@Tag(name = "Flashcards", description = "Decks, cards and spaced-repetition study")
public class FlashcardController {
    private final FlashcardService service;

    public FlashcardController(FlashcardService service) {
        this.service = service;
    }

    @GetMapping("/decks")
    public List<FlashcardService.DeckView> decks(Authentication auth, @RequestParam(defaultValue = "false") boolean teaching) {
        return service.mine(auth.getName(), teaching);
    }

    @PostMapping("/decks")
    @ResponseStatus(HttpStatus.CREATED)
    public FlashcardService.DeckView create(Authentication auth, @Valid @RequestBody FlashcardService.DeckRequest r) {
        return service.create(auth.getName(), r);
    }

    @GetMapping("/decks/{id}")
    public FlashcardService.DeckDetail get(@PathVariable Long id, Authentication auth) {
        return service.get(id, auth.getName());
    }

    @PutMapping("/decks/{id}")
    public FlashcardService.DeckView update(@PathVariable Long id, Authentication auth, @Valid @RequestBody FlashcardService.DeckRequest r) {
        return service.update(id, auth.getName(), r);
    }

    @DeleteMapping("/decks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication auth) {
        service.delete(id, auth.getName());
    }

    @PostMapping("/decks/{id}/cards")
    @ResponseStatus(HttpStatus.CREATED)
    public FlashcardService.CardView addCard(@PathVariable Long id, Authentication auth, @Valid @RequestBody FlashcardService.CardRequest r) {
        return service.addCard(id, auth.getName(), r);
    }

    @PostMapping("/decks/{id}/import")
    public List<FlashcardService.CardView> importText(@PathVariable Long id, Authentication auth, @RequestBody Map<String, String> body) {
        return service.importText(id, auth.getName(), body.get("text"));
    }

    @GetMapping("/decks/{id}/study")
    public List<FlashcardService.CardView> study(@PathVariable Long id, Authentication auth, @RequestParam(defaultValue = "20") int limit,
                                                 @RequestParam(defaultValue = "false") boolean all) {
        return service.study(id, auth.getName(), Math.min(limit, 200), all);
    }

    @PutMapping("/cards/{id}")
    public FlashcardService.CardView updateCard(@PathVariable Long id, Authentication auth, @Valid @RequestBody FlashcardService.CardRequest r) {
        return service.updateCard(id, auth.getName(), r);
    }

    @DeleteMapping("/cards/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCard(@PathVariable Long id, Authentication auth) {
        service.deleteCard(id, auth.getName());
    }

    @PostMapping(value = "/cards/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FlashcardService.CardView image(@PathVariable Long id, Authentication auth, @RequestPart("file") MultipartFile file) {
        return service.setImage(id, auth.getName(), file);
    }

    @DeleteMapping("/cards/{id}/image")
    public FlashcardService.CardView removeImage(@PathVariable Long id, Authentication auth) {
        return service.removeImage(id, auth.getName());
    }

    @PostMapping("/cards/{id}/review")
    public FlashcardService.ReviewResult review(@PathVariable Long id, Authentication auth, @RequestBody Map<String, String> body) {
        FlashcardService.Rating rating;
        try {
            rating = FlashcardService.Rating.valueOf(String.valueOf(body.get("rating")).toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "rating must be AGAIN, HARD, GOOD or EASY");
        }
        return service.review(id, auth.getName(), rating);
    }
}
