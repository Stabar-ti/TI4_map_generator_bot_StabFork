package ti4.spring.service.userdeckpreset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Entity
@Table(
        name = "user_deck_preset",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "slot"}),
        indexes = @Index(name = "idx_user_deck_preset_user", columnList = "user_id"))
class UserDeckPresetEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "slot", nullable = false)
    private int slot;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "config_json", nullable = false, columnDefinition = "TEXT")
    private String configJson;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    UserDeckPresetEntity(String userId, int slot) {
        this.userId = userId;
        this.slot = slot;
    }

    void replace(String name, String configJson) {
        this.name = name;
        this.configJson = configJson;
        this.updatedAt = Instant.now();
    }

    UserDeckPreset toPreset() {
        return new UserDeckPreset(slot, name, configJson, updatedAt);
    }
}
