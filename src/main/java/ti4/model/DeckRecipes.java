package ti4.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeckRecipes {

    private Map<String, DeckRecipe> recipes = new LinkedHashMap<>();

    public Map<String, DeckRecipe> getRecipes() {
        if (recipes == null) recipes = new LinkedHashMap<>();
        return recipes;
    }

    public DeckRecipe get(String slotKey) {
        DeckRecipe recipe = getRecipes().get(slotKey);
        return recipe == null || recipe.isEmpty() ? null : recipe;
    }

    public void put(String slotKey, DeckRecipe recipe) {
        if (recipe == null || recipe.isEmpty()) {
            getRecipes().remove(slotKey);
        } else {
            getRecipes().put(slotKey, recipe);
        }
    }

    @JsonIgnore
    public boolean isEmpty() {
        return getRecipes().values().stream().allMatch(recipe -> recipe == null || recipe.isEmpty());
    }
}
