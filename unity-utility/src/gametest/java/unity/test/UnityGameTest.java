package unity.test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import unity.UnityClient;
import unity.modules.Module;

/**
 * The whole client in a real game. {@code UNITY_SUITE} picks some of: interface, arranging, world, finds, underground, hidden, guard, shown, down, sus, packets, visuals, construction, pictures, look.
 * Without it, everything but the last two runs.
 */
@SuppressWarnings("UnstableApiUsage")
public final class UnityGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        String wanted = System.getenv().getOrDefault("UNITY_SUITE", "interface,arranging,mode,behind,world,finds,blocks,underground,hidden,guard,shown,down,sus,packets,visuals,tools,kit,rtp,pearl,life,hunt,travel,fly,marks,dig,seed,end,keep,aim,leave,screen,style,moves,wear,pet,menu");
        Driver d = new Driver(game);
        // Rendering in software has to keep up with the test.
        d.tell(() -> {
            UnityClient.mc().options.renderDistance().set(5);
            UnityClient.mc().options.simulationDistance().set(5);
            UnityClient.mc().options.menuBackgroundBlurriness().set(0);
            UnityClient.mc().options.enableVsync().set(false);
        });
        Set<String> on = d.ask(() -> UnityClient.get().modules.all().stream().filter(Module::isEnabled).map(m -> m.id).filter(id -> !id.equals("base-mode")).collect(Collectors.toSet()));
        for (String suite : List.of(wanted.split(","))) {
            // Each starts like a fresh install, whatever the one before it switched on or off.
            d.tell(() -> UnityClient.get().modules.all().forEach(m -> {
                m.setEnabled(on.contains(m.id));
                m.resetSettings();
            }));
            switch (suite) {
                case "terraincheck" -> TerrainCheck.run(d);
                case "interface" -> InterfaceSuite.run(d);
                case "dropdown" -> DropdownSuite.run(d);
                case "stash" -> StashSuite.run(d);
                case "maskedstash" -> StashSuite.runMasked(d);
                case "construction" -> ConstructionSuite.run(d);
                case "cathedral" -> CathedralSuite.run(d);
                case "arranging" -> InterfaceSuite.arranging(d);
                case "world" -> WorldSuite.run(d);
                case "finds" -> FindsSuite.run(d);
                case "blocks" -> BlockSuite.run(d);
                case "underground" -> UndergroundSuite.run(d);
                case "hidden" -> HiddenSuite.run(d);
                case "guard" -> GuardSuite.run(d, false);
                case "shown" -> GuardSuite.run(d, true);
                case "down" -> DownSuite.run(d);
                case "light" -> LightSuite.run(d);
                case "sus" -> SusSuite.run(d);
                case "packets" -> PacketSuite.run(d);
                case "visuals" -> VisualSuite.run(d);
                case "tools" -> ToolSuite.run(d);
                case "rtp" -> RtpSuite.run(d);
                case "pearl" -> PearlSuite.run(d);
                case "hunt" -> HuntSuite.run(d);
                case "travel" -> TravelSuite.run(d);
                case "marks" -> MarkSuite.run(d);
                case "fly" -> FlySuite.run(d);
                case "dig" -> DigSuite.run(d);
                case "seed" -> SeedSuite.run(d);
                case "end" -> EndSuite.run(d);
                case "mode" -> ModeSuite.run(d);
                case "behind" -> BehindSuite.run(d);
                case "macro" -> MacroSuite.run(d);
                case "chamber" -> ChamberSuite.run(d);
                case "menu" -> MenuSuite.run(d);
                case "screen" -> ScreenSuite.run(d);
                case "style" -> StyleSuite.run(d);
                case "show" -> ShowSuite.run(d);
                case "moves" -> MovesSuite.run(d);
                case "wear" -> WearSuite.run(d);
                case "pet" -> PetSuite.run(d);
                case "aim" -> AimSuite.run(d);
                case "empty" -> EmptySuite.run(d);
                case "leave" -> LeaveSuite.run(d);
                case "keep" -> KeepSuite.run(d);
                case "life" -> LifeSuite.run(d);
                case "kit" -> KitSuite.run(d);
                case "farm" -> FarmSuite.run(d);
                case "builder" -> BuilderSuite.run(d);
                case "config" -> ConfigSuite.run(d);
                case "pictures" -> PictureSuite.run(d);
                case "look" -> LookSuite.run(d);
                default -> throw new IllegalArgumentException("No suite called " + suite);
            }
        }
        d.finish();
    }
}
