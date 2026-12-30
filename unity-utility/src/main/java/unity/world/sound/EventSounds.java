package unity.world.sound;

/** Sounds the server doesn't name: it sends a number for what happened, and Minecraft knows the sound that goes with it. */
public final class EventSounds {
    private EventSounds() {}

    /** The name of the sound, or null if it has none. Blocks that break (2001) say themselves what they are. */
    public static String of(int event) {
        return switch (event) {
            case 1000, 1001 -> "block.dispenser." + (event == 1000 ? "dispense" : "fail");
            case 1002 -> "block.dispenser.launch";
            case 1004 -> "entity.firework_rocket.shoot";
            case 1009 -> "block.fire.extinguish";
            case 1010 -> "block.jukebox.play";
            case 1015 -> "entity.ghast.warn";
            case 1016 -> "entity.ghast.shoot";
            case 1017 -> "entity.ender_dragon.shoot";
            case 1018 -> "entity.blaze.shoot";
            case 1019 -> "entity.zombie.attack_wooden_door";
            case 1020 -> "entity.zombie.attack_iron_door";
            case 1021 -> "entity.zombie.break_wooden_door";
            case 1022 -> "entity.wither.break_block";
            case 1023 -> "entity.wither.spawn";
            case 1024 -> "entity.wither.shoot";
            case 1025 -> "entity.bat.takeoff";
            case 1026 -> "entity.zombie.infect";
            case 1027 -> "entity.zombie_villager.converted";
            case 1028 -> "entity.ender_dragon.death";
            case 1029 -> "block.anvil.destroy";
            case 1030 -> "block.anvil.use";
            case 1031 -> "block.anvil.land";
            case 1035 -> "block.brewing_stand.brew";
            case 1038 -> "block.end_portal.spawn";
            case 1039 -> "entity.phantom.bite";
            case 1040 -> "entity.zombie.converted_to_drowned";
            case 1041 -> "entity.husk.converted_to_zombie";
            case 1042 -> "block.grindstone.use";
            case 1043 -> "item.book.page_turn";
            case 1044 -> "block.smithing_table.use";
            case 1045 -> "block.pointed_dripstone.land";
            case 1048 -> "entity.skeleton.converted_to_stray";
            case 1049 -> "block.crafter.craft";
            case 1050 -> "block.crafter.fail";
            case 1051 -> "entity.wind_charge.throw";
            case 1500 -> "block.composter.fill_success";
            case 1501 -> "block.lava.extinguish";
            case 1502 -> "block.redstone_torch.burnout";
            case 1503 -> "block.end_portal_frame.fill";
            case 1505 -> "item.bone_meal.use";
            case 2002, 2007 -> "entity.splash_potion.break";
            case 3000 -> "block.end_gateway.spawn";
            case 3001 -> "entity.ender_dragon.growl";
            case 3003 -> "item.honeycomb.wax_on";
            default -> null;
        };
    }
}
