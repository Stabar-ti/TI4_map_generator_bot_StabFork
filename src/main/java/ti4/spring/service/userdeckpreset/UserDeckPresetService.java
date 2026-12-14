package ti4.spring.service.userdeckpreset;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ti4.game.persistence.DatabasePersistenceGate;
import ti4.spring.context.SpringContext;

@Service
@RequiredArgsConstructor
public class UserDeckPresetService {

    public static final int MAX_SLOTS = 10;
    public static final int MAX_CONFIG_LENGTH = 40_000;
    public static final int MAX_NAME_LENGTH = 60;

    private final UserDeckPresetRepository repository;
    private final TransactionTemplate transactionTemplate;

    public static UserDeckPresetService getBean() {
        return SpringContext.getBean(UserDeckPresetService.class);
    }

    public static boolean isValidSlot(int slot) {
        return slot >= 1 && slot <= MAX_SLOTS;
    }

    public boolean isAvailable() {
        return !DatabasePersistenceGate.isDisabled();
    }

    public List<UserDeckPreset> list(String userId) {
        if (!isAvailable()) return List.of();
        return repository.findByUserIdOrderBySlot(userId).stream()
                .map(UserDeckPresetEntity::toPreset)
                .toList();
    }

    public Optional<UserDeckPreset> find(String userId, int slot) {
        if (!isAvailable() || !isValidSlot(slot)) return Optional.empty();
        return repository.findByUserIdAndSlot(userId, slot).map(UserDeckPresetEntity::toPreset);
    }

    public void save(String userId, int slot, String name, String configJson) {
        if (!isValidSlot(slot)) throw new IllegalArgumentException("Slot must be 1 to " + MAX_SLOTS + ".");
        if (configJson.length() > MAX_CONFIG_LENGTH) {
            throw new IllegalArgumentException("The deck config is too large to store (" + configJson.length()
                    + " characters, limit " + MAX_CONFIG_LENGTH + ").");
        }
        String cleanName = StringUtils.abbreviate(StringUtils.defaultIfBlank(name, "Slot " + slot), MAX_NAME_LENGTH);
        try {
            upsert(userId, slot, cleanName, configJson);
        } catch (DataIntegrityViolationException e) {
            upsert(userId, slot, cleanName, configJson);
        }
    }

    private void upsert(String userId, int slot, String name, String configJson) {
        transactionTemplate.executeWithoutResult(_ -> {
            UserDeckPresetEntity entity = repository
                    .findByUserIdAndSlot(userId, slot)
                    .orElseGet(() -> new UserDeckPresetEntity(userId, slot));
            entity.replace(name, configJson);
            repository.saveAndFlush(entity);
        });
    }

    public boolean delete(String userId, int slot) {
        Long deleted = transactionTemplate.execute(_ -> repository.deleteByUserIdAndSlot(userId, slot));
        return deleted != null && deleted > 0;
    }
}
