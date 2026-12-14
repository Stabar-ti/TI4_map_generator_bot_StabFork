package ti4.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class DeckRecipe {

    public static final int MAX_COPIES = 3;

    private List<String> addDecks = new ArrayList<>();
    private List<String> addCards = new ArrayList<>();
    private List<String> removeCards = new ArrayList<>();
    private Map<String, Integer> copies = new LinkedHashMap<>();
    private Integer allCopies;

    public static DeckRecipe copyOf(DeckRecipe recipe) {
        DeckRecipe copy = new DeckRecipe();
        if (recipe == null) return copy;
        copy.addDecks = new ArrayList<>(recipe.getAddDecks());
        copy.addCards = new ArrayList<>(recipe.getAddCards());
        copy.removeCards = new ArrayList<>(recipe.getRemoveCards());
        copy.copies = new LinkedHashMap<>(recipe.getCopies());
        copy.allCopies = recipe.allCopies;
        return copy;
    }

    public List<String> getAddDecks() {
        if (addDecks == null) addDecks = new ArrayList<>();
        return addDecks;
    }

    public List<String> getAddCards() {
        if (addCards == null) addCards = new ArrayList<>();
        return addCards;
    }

    public List<String> getRemoveCards() {
        if (removeCards == null) removeCards = new ArrayList<>();
        return removeCards;
    }

    public Map<String, Integer> getCopies() {
        if (copies == null) copies = new LinkedHashMap<>();
        return copies;
    }

    @JsonIgnore
    public int getAllCopiesOrOne() {
        return allCopies == null ? 1 : Math.clamp(allCopies, 1, MAX_COPIES);
    }

    @JsonIgnore
    public boolean hasAdditions() {
        return !getAddDecks().isEmpty() || !getAddCards().isEmpty();
    }

    @JsonIgnore
    public boolean hasCopies() {
        return getAllCopiesOrOne() > 1 || getCopies().values().stream().anyMatch(count -> count != null && count > 1);
    }

    @JsonIgnore
    public boolean isRemoveOnly() {
        return !isEmpty() && !hasAdditions() && !hasCopies();
    }

    @JsonIgnore
    public boolean isEmpty() {
        return getRemoveCards().isEmpty() && !hasAdditions() && getCopies().isEmpty() && getAllCopiesOrOne() == 1;
    }
}
