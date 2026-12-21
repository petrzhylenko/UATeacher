package ua.uateacher.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.ParentApi;
import ua.uateacher.contract.model.MeResponse;
import ua.uateacher.service.ParentService;

@RestController
@RequiredArgsConstructor
public class ParentController implements ParentApi {
    private final ParentService parents;

    @Override
    public MeResponse getMe() {
        return parents.me();
    }
}
