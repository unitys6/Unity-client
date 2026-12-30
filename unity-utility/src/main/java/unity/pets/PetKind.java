package unity.pets;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.level.block.WeatheringCopper;
import unity.UnityClient;

/** What can be a pet: Minecraft's own animals and home-made ones, how large they are as one, and the looks they come in. */
public enum PetKind {
    CAT(EntityType.CAT, false, 0.5f, 0.6f, 1, "tabby", () -> registered(Registries.CAT_VARIANT)),
    FOX(EntityType.FOX, false, 0.5f, 0.6f, 0.9f, "red", () -> named(Fox.Variant.values())),
    WOLF(EntityType.WOLF, false, 0.5f, 0.75f, 0.9f, "pale", () -> registered(Registries.WOLF_VARIANT)),
    PANDA(EntityType.PANDA, false, 1.2f, 1.25f, 0.5f, "normal", () -> named(Panda.Gene.values())),
    CHICK(EntityType.CHICKEN, false, 0.3f, 0.4f, 1.1f, "temperate", () -> registered(Registries.CHICKEN_VARIANT)),
    FROG(EntityType.FROG, false, 0.5f, 0.5f, 1, "temperate", () -> registered(Registries.FROG_VARIANT)),
    AXOLOTL(EntityType.AXOLOTL, false, 0.6f, 0.42f, 1, "blue", () -> named(Axolotl.Variant.values())),
    COPPER_GOLEM(EntityType.COPPER_GOLEM, false, 0.45f, 0.95f, 0.8f, "unaffected", () -> named(WeatheringCopper.WeatherState.values())),
    MINI_YOU(EntityType.PLAYER, false, 0.6f, 1.8f, 0.42f, null, List::of),
    CREEPER(EntityType.CREEPER, false, 0.6f, 1.7f, 0.42f, null, List::of),
    ENDERMAN(EntityType.ENDERMAN, false, 0.6f, 2.9f, 0.32f, null, List::of),
    IRON_GOLEM(EntityType.IRON_GOLEM, false, 1.4f, 2.7f, 0.28f, null, List::of),
    WARDEN(EntityType.WARDEN, false, 0.9f, 2.9f, 0.28f, null, List::of),
    TUNG_TUNG_TUNG_SAHUR(false, 0.6f, 1.75f, 0.55f),
    TRALALERO_TRALALA(false, 0.7f, 1.1f, 0.6f),
    BALLERINA_CAPPUCCINA(false, 0.5f, 1.45f, 0.55f),
    CAPYBARA(false, 0.6f, 0.95f, 0.6f),
    ROBOT(false, 0.6f, 1.3f, 0.55f),
    PARROT(EntityType.PARROT, true, 0.4f, 0.7f, 0.95f, "red_blue", () -> named(Parrot.Variant.values())),
    ALLAY(EntityType.ALLAY, true, 0.35f, 0.6f, 1, null, List::of),
    BEE(EntityType.BEE, true, 0.5f, 0.5f, 0.75f, null, List::of),
    GHASTLING(EntityType.HAPPY_GHAST, true, 0.7f, 0.7f, 0.7f, null, List::of),
    DRAGON(EntityType.ENDER_DRAGON, true, 0.7f, 0.4f, 0.09f, null, List::of),
    GHOST(true, 0.6f, 1.2f, 0.55f),
    UFO(true, 1.1f, 0.9f, 0.6f);

    public final boolean flies;
    /** The body at size 1. {@code size} is what it's drawn at. */
    final float width, height, size;
    private final EntityType<?> type;
    private final String usual;
    private final Supplier<List<String>> looks;
    /** Drawn by {@link Puppet}. Minecraft takes it for a pig nobody sees. */
    public final boolean homemade;

    PetKind(EntityType<?> type, boolean flies, float width, float height, float size, String usual, Supplier<List<String>> looks) {
        this(type, flies, width, height, size, usual, looks, false);
    }

    PetKind(boolean flies, float width, float height, float size) {
        this(EntityType.PIG, flies, width, height, size, null, List::of, true);
    }

    PetKind(EntityType<?> type, boolean flies, float width, float height, float size, String usual, Supplier<List<String>> looks, boolean homemade) {
        this.homemade = homemade;
        this.type = type;
        this.flies = flies;
        this.width = width;
        this.height = height;
        this.size = size;
        this.usual = usual;
        this.looks = looks;
    }

    /** Whether there's more than one coat, colour or character. */
    public boolean varied() {
        return usual != null;
    }

    public boolean collar() {
        return this == CAT || this == WOLF;
    }

    /** The names of its looks, for the menu. Some of them the server decides on. */
    public List<String> looks() {
        return looks.get();
    }

    /** One of its own, known to nobody but the renderer. */
    LivingEntity make(ClientLevel level) {
        LivingEntity made = switch (this) {
            case MINI_YOU -> new MiniYou(level);
            // Only the server can tell one in the world to dance.
            case ALLAY -> new DancingAllay(level);
            default -> (LivingEntity) type.create(level, EntitySpawnReason.LOAD);
        };
        if (made == null) return null;
        made.setSilent(true);
        if (made instanceof TamableAnimal t) t.setTame(true, false);
        if (made instanceof AgeableMob a && (this == CHICK || this == GHASTLING)) a.setBaby(true);
        return made;
    }

    /** Gives it one of its looks. A name it doesn't know means the usual one. */
    void look(LivingEntity pet, String look) {
        if (usual == null) return;
        List<String> all = looks();
        String name = all.contains(look) ? look : all.contains(usual) ? usual : all.isEmpty() ? null : all.getFirst();
        if (name == null) return;
        switch (this) {
            case CAT -> pet.setComponent(DataComponents.CAT_VARIANT, holder(Registries.CAT_VARIANT, name));
            case WOLF -> pet.setComponent(DataComponents.WOLF_VARIANT, holder(Registries.WOLF_VARIANT, name));
            case FROG -> pet.setComponent(DataComponents.FROG_VARIANT, holder(Registries.FROG_VARIANT, name));
            case CHICK -> ((Chicken) pet).setVariant(holder(Registries.CHICKEN_VARIANT, name));
            case FOX -> pet.setComponent(DataComponents.FOX_VARIANT, one(Fox.Variant.values(), name));
            case AXOLOTL -> pet.setComponent(DataComponents.AXOLOTL_VARIANT, one(Axolotl.Variant.values(), name));
            case PARROT -> pet.setComponent(DataComponents.PARROT_VARIANT, one(Parrot.Variant.values(), name));
            case PANDA -> {
                // Two of its characters only show when both genes are the same.
                ((Panda) pet).setMainGene(one(Panda.Gene.values(), name));
                ((Panda) pet).setHiddenGene(one(Panda.Gene.values(), name));
            }
            case COPPER_GOLEM -> ((CopperGolem) pet).setWeatherState(one(WeatheringCopper.WeatherState.values(), name));
            default -> { }
        }
    }

    /** What it says when it's petted. */
    SoundEvent voice(LivingEntity pet) {
        return switch (this) {
            case CAT -> SoundEvents.CAT_PURREOW;
            case FOX -> SoundEvents.FOX_AMBIENT;
            case WOLF -> pet instanceof Wolf ? SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CUTE).ambientSound().value() : null;
            case PANDA -> SoundEvents.PANDA_AMBIENT;
            case CHICK -> SoundEvents.CHICKEN_AMBIENT;
            case FROG -> SoundEvents.FROG_AMBIENT;
            case AXOLOTL -> SoundEvents.AXOLOTL_IDLE_AIR;
            case COPPER_GOLEM -> SoundEvents.COPPER_GOLEM_SPIN;
            case MINI_YOU -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case PARROT -> SoundEvents.PARROT_AMBIENT;
            case ALLAY -> SoundEvents.ALLAY_AMBIENT_WITH_ITEM;
            case BEE -> SoundEvents.BEE_POLLINATE;
            case GHASTLING -> SoundEvents.GHASTLING_AMBIENT;
            case DRAGON -> SoundEvents.ENDER_DRAGON_AMBIENT;
            case CREEPER -> SoundEvents.CREEPER_HURT;
            case ENDERMAN -> SoundEvents.ENDERMAN_AMBIENT;
            case IRON_GOLEM -> SoundEvents.IRON_GOLEM_REPAIR;
            case WARDEN -> SoundEvents.WARDEN_TENDRIL_CLICKS;
            // His bat does the talking.
            case TUNG_TUNG_TUNG_SAHUR -> null;
            case TRALALERO_TRALALA -> SoundEvents.DOLPHIN_PLAY;
            case BALLERINA_CAPPUCCINA -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case CAPYBARA -> SoundEvents.SNIFFER_HAPPY;
            case ROBOT -> SoundEvents.NOTE_BLOCK_BIT.value();
            case GHOST -> SoundEvents.VEX_AMBIENT;
            case UFO -> SoundEvents.BEACON_ACTIVATE;
        };
    }

    /** Small ones have high voices. */
    float pitch() {
        return switch (this) {
            case DRAGON, UFO -> 1.9f;
            case CHICK, PANDA, CREEPER, ENDERMAN, IRON_GOLEM, WARDEN, CAPYBARA, TRALALERO_TRALALA -> 1.4f;
            case MINI_YOU, ROBOT -> 1.6f;
            default -> 1.1f;
        };
    }

    // ------------------------------------------------------------ names

    private static <T> List<String> registered(ResourceKey<Registry<T>> key) {
        ClientLevel level = UnityClient.mc().level;
        return level == null ? List.of() : level.registryAccess().lookup(key).map(r -> r.listElements().map(h -> h.key().identifier().getPath()).sorted().toList()).orElse(List.of());
    }

    private static <T> Holder<T> holder(ResourceKey<Registry<T>> key, String name) {
        return UnityClient.mc().level.registryAccess().lookupOrThrow(key).listElements().filter(h -> h.key().identifier().getPath().equals(name)).findFirst().orElseThrow();
    }

    private static <T extends StringRepresentable> List<String> named(T[] all) {
        return Arrays.stream(all).map(StringRepresentable::getSerializedName).toList();
    }

    private static <T extends StringRepresentable> T one(T[] all, String name) {
        return Arrays.stream(all).filter(v -> v.getSerializedName().equals(name)).findFirst().orElse(all[0]);
    }

    /** Dances when it's told to by you. */
    static final class DancingAllay extends Allay {
        private boolean dances;
        private int since;
        private float turned, turnedBefore;

        private DancingAllay(ClientLevel level) {
            super(EntityType.ALLAY, level);
        }

        void dances(boolean dances) {
            since = dances ? since + 1 : 0;
            this.dances = dances;
            turnedBefore = turned;
            turned = dances ? Math.clamp(turned + (isSpinning() ? 1 : -1), 0, 15) : 0;
        }

        @Override
        public boolean isDancing() {
            return dances;
        }

        @Override
        public boolean isSpinning() {
            return since % 55 < 15;
        }

        @Override
        public float getSpinningProgress(float partial) {
            return (turnedBefore + (turned - turnedBefore) * partial) / 15;
        }
    }
}
