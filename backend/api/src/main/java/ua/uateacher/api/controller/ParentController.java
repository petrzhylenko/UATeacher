package ua.uateacher.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.dto.MeResponse;
import ua.uateacher.service.ParentService;

@RestController
@RequestMapping("/api/parent")
@RequiredArgsConstructor
public class ParentController {
    private final ParentService parents;

    /** ARCH-06 §4.2. */
    @GetMapping("/me")
    public MeResponse me() {
        return parents.me();
    }
}
