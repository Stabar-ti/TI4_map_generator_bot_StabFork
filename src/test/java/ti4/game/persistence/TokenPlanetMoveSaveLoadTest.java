package ti4.game.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.dv8tion.jda.api.components.buttons.Button;
import org.junit.jupiter.api.Test;
import ti4.game.Game;
import ti4.game.Player;
import ti4.game.Tile;
import ti4.helpers.Units;
import ti4.helpers.Units.UnitType;
import ti4.service.map.TokenPlanetService;
import ti4.service.tactical.TacticalActionService;
import ti4.testUtils.BaseTi4Test;

class TokenPlanetMoveSaveLoadTest extends BaseTi4Test {

    private static final String CHARON = "charontoken";
    private static final String AVERNUS = "avernus";
    private static final String CHARON_HOME = "frac5";

    private static List<String> positionsHolding(Game game, String planet) {
        return game.getTileMap().values().stream()
                .filter(tile -> tile.getUnitHolders().containsKey(planet))
                .map(Tile::getPosition)
                .toList();
    }

    private static Game fogGameWithCharon(TestGameHarness harness) {
        Game game = harness.load();
        game.setFowMode(true);
        Tile origin = new Tile("fracture15", CHARON_HOME);
        origin.addToken("charontoken.png", "space");
        game.setTile(origin);
        return game;
    }

    private static Game moveAndReload(TestGameHarness harness, Game game, String planet, String destination) {
        TokenPlanetService.moveTokenPlanet(game, null, game.getTileByPosition(destination), planet);
        return saveAndReload(harness, game);
    }

    private static Game saveAndReload(TestGameHarness harness, Game game) {
        GameSaveService.save(game, "test");
        return harness.load();
    }

    @Test
    void charonFollowsEveryMoveAcrossReloads() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            // Charon is printed on its tile, so loading that tile creates it there again.
            Game game = moveAndReload(harness, fogGameWithCharon(harness), CHARON, "101");
            assertThat(positionsHolding(game, CHARON)).containsExactly("101");

            game = moveAndReload(harness, game, CHARON, "102");
            assertThat(positionsHolding(game, CHARON)).containsExactly("102");
            assertThat(game.getTileByPosition("101").getSpaceUnitHolder().getTokenList())
                    .doesNotContain("charontoken.png");

            game = moveAndReload(harness, game, CHARON, CHARON_HOME);
            assertThat(positionsHolding(game, CHARON)).containsExactly(CHARON_HOME);
        }
    }

    @Test
    void charonStaysOnItsPrintedTileUntilItMoves() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = saveAndReload(harness, fogGameWithCharon(harness));
            assertThat(positionsHolding(game, CHARON)).containsExactly(CHARON_HOME);
        }
    }

    @Test
    void aGameSavedWithTheLeftoverCopyIsRepairedOnLoad() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = fogGameWithCharon(harness);
            TokenPlanetService.addTokenPlanetToTile(game, game.getTileByPosition("101"), CHARON);
            assertThat(positionsHolding(game, CHARON)).hasSize(2);

            assertThat(positionsHolding(saveAndReload(harness, game), CHARON)).containsExactly("101");
        }
    }

    @Test
    void aLeftoverCopyWithUnitsIsKeptSoNoUnitsAreLost() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = fogGameWithCharon(harness);
            Player player = game.getRealPlayers().getFirst();
            game.getTileByPosition(CHARON_HOME)
                    .addUnit(CHARON, Units.getUnitKey(UnitType.Infantry, player.getColorID()), 1);
            TokenPlanetService.addTokenPlanetToTile(game, game.getTileByPosition("101"), CHARON);

            assertThat(positionsHolding(saveAndReload(harness, game), CHARON))
                    .containsExactlyInAnyOrder(CHARON_HOME, "101");
        }
    }

    @Test
    void bothMovablePlanetsAreOfferedAndFollowInFog() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = fogGameWithCharon(harness);
            Player player = game.getRealPlayers().getFirst();
            player.addPlanet(CHARON);
            player.addPlanet(AVERNUS);
            player.addBreakthrough("muaatbt");
            player.getBreakthroughUnlocked().put("muaatbt", true);
            TokenPlanetService.addTokenPlanetToTile(game, game.getTileByPosition("101"), AVERNUS);
            game.getTileByPosition("102").addUnit("space", Units.getUnitKey(UnitType.Warsun, player.getColorID()), 1);
            // Charon follows any ship, Avernus only a war sun.
            game.getTileByPosition("102").addUnit("space", Units.getUnitKey(UnitType.Cruiser, player.getColorID()), 1);
            game.setActiveSystem("102");

            Game reloaded = saveAndReload(harness, game);
            assertThat(landingButtonIds(reloaded))
                    .contains(
                            "FFCC_" + player.getFaction() + "_moveCharon_102",
                            "FFCC_" + player.getFaction() + "_moveAvernus_102");

            reloaded = moveAndReload(harness, reloaded, AVERNUS, "102");
            reloaded = moveAndReload(harness, reloaded, CHARON, "102");
            assertThat(positionsHolding(reloaded, AVERNUS)).containsExactly("102");
            assertThat(positionsHolding(reloaded, CHARON)).containsExactly("102");
        }
    }

    private static List<String> landingButtonIds(Game game) {
        return TacticalActionService.getLandingUnitsButtons(
                        game, game.getRealPlayers().getFirst(), game.getTileByPosition("102"))
                .stream()
                .map(Button::getCustomId)
                .toList();
    }
}
