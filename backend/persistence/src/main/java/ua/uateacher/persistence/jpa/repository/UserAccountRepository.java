package ua.uateacher.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.UserAccount;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID>, WithInsert<UserAccount> {
    boolean existsByUsername(String username);
}
