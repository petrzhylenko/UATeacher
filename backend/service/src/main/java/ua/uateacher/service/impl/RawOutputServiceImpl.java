package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ua.uateacher.persistence.mongo.document.AiAnalysisResult;
import ua.uateacher.persistence.mongo.repository.AiAnalysisResultRepository;
import ua.uateacher.service.RawOutputService;
import ua.uateacher.service.model.RawOutput;

@Service
@RequiredArgsConstructor
@Slf4j
public class RawOutputServiceImpl implements RawOutputService {
    private final AiAnalysisResultRepository results;
    private final Clock clock;

    @Override
    public String save(RawOutput o) {
        var saved = results.save(new AiAnalysisResult(
                null,
                o.householdId().toString(),
                1,
                clock.instant(),
                o.kind(),
                new AiAnalysisResult.OwnerRef(
                        o.ownerType(),
                        Objects.isNull(o.ownerId()) ? null : o.ownerId().toString()),
                o.promptVersion(),
                o.invocationId().toString(),
                o.rawOutput(),
                new AiAnalysisResult.ValidationResult(o.accepted(), o.violations())));
        log.debug("Raw output of invocation {} stored as {} (accepted={})", o.invocationId(), saved.id(), o.accepted());
        return saved.id();
    }
}
