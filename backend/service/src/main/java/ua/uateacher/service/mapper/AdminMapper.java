package ua.uateacher.service.mapper;

import java.util.List;
import org.mapstruct.Mapper;
import ua.uateacher.contract.model.DeadLetterResponse;
import ua.uateacher.persistence.jpa.entity.DeadLetter;

/** Admin views → API DTOs. */
@Mapper
public interface AdminMapper {
    DeadLetterResponse deadLetter(DeadLetter d);

    List<DeadLetterResponse> deadLetters(List<DeadLetter> d);
}
