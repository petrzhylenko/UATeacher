package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.UserAccount;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID>, WithInsert<UserAccount> {
    boolean existsByUsername(String username);

    @Query("select a from UserAccount a where lower(a.username) = lower(:username)")
    Optional<UserAccount> findByLogin(String username);
}
