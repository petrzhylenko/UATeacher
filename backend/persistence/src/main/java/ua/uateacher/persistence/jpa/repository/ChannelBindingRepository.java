package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.common.domain.BindingStatus;
import ua.uateacher.common.domain.Channel;
import ua.uateacher.persistence.jpa.entity.ChannelBinding;

public interface ChannelBindingRepository extends JpaRepository<ChannelBinding, UUID> {
    Optional<ChannelBinding> findByPairingCodeHashAndStatus(String pairingCodeHash, BindingStatus status);

    Optional<ChannelBinding> findByChannelAndExternalUserIdAndStatus(
            Channel channel, String externalUserId, BindingStatus status);

    List<ChannelBinding> findByHouseholdIdAndStatusOrderByCreatedAt(UUID householdId, BindingStatus status);

    List<ChannelBinding> findByHouseholdIdAndStatusInOrderByCreatedAtDesc(
            UUID householdId, Collection<BindingStatus> statuses);

    List<ChannelBinding> findByParentIdAndStatus(UUID parentId, BindingStatus status);
}
