package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.model.MeResponse;
import ua.uateacher.persistence.jpa.entity.Parent;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.service.ParentService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ParentServiceImpl implements ParentService {
    private static final List<String> ROLES = List.of("PARENT", "ADMIN");

    private final ParentRepository parents;

    /** {@code onboardingComplete} stays false until the onboarding wizard exists (S-02.5). */
    @Override
    public MeResponse me() {
        var ctx = RequestContext.require();
        Parent p = parents.findByIdAndHouseholdId(ctx.actor().uuid(), ctx.householdId())
                .orElseThrow(() -> notFound("Parent"));
        return new MeResponse(
                p.getId(),
                p.getDisplayName(),
                ROLES,
                p.getHouseholdId(),
                p.getHousehold().getTimezone(),
                false);
    }
}
