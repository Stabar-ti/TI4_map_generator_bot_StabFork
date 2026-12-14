package ti4.spring.service.userdeckpreset;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface UserDeckPresetRepository extends JpaRepository<UserDeckPresetEntity, Long> {

    List<UserDeckPresetEntity> findByUserIdOrderBySlot(String userId);

    Optional<UserDeckPresetEntity> findByUserIdAndSlot(String userId, int slot);

    long deleteByUserIdAndSlot(String userId, int slot);
}
