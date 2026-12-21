package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.dto.DeadLetterResponse;
import ua.uateacher.service.DeadLetterService;

/** Admin view of failed messages (parent = admin in the MVP, D-1). */
@RestController
@RequestMapping("/api/parent/admin/dead-letters")
@RequiredArgsConstructor
public class DeadLetterController {
    private final DeadLetterService deadLetters;

    @GetMapping
    public List<DeadLetterResponse> list(@RequestParam(required = false) String status) {
        return deadLetters.list(status);
    }

    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void replay(@PathVariable UUID id) {
        deadLetters.replay(id);
    }

    @PostMapping("/{id}/discard")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discard(@PathVariable UUID id) {
        deadLetters.discard(id);
    }
}
