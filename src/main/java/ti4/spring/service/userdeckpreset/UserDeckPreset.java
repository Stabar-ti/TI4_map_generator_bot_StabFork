package ti4.spring.service.userdeckpreset;

import java.time.Instant;

public record UserDeckPreset(int slot, String name, String configJson, Instant updatedAt) {}
