package platformer.engine.audio.types;

import platformer.shared.utils.ValueEnum;

/**
 * Enum representing all available sound effects in the game with optional per-sound mix gain multipliers.
 */
public enum Sound implements ValueEnum<String> {
    // Player
    SLASH_1("player/SwordSlash1"),
    SLASH_2("player/SwordSlash2"),
    SLASH_3("player/SwordSlash3"),
    DASH("player/Dash"),

    // Combat
    ENEMY_HIT_1("combat/EnemyHit1"),
    ENEMY_HIT_2("combat/EnemyHit2"),
    ENEMY_BLOCK_1("combat/EnemyBlock1"),
    ENEMY_BLOCK_2("combat/EnemyBlock2"),
    SWORD_BLOCK_1("combat/SwordBlock1"),
    SWORD_BLOCK_2("combat/SwordBlock2"),
    SWORD_BLOCK_3("combat/SwordBlock3"),

    // Environment
    CRATE_BREAK_1("env/CrateBreak1"),
    CRATE_BREAK_2("env/CrateBreak2"),
    ARROW("env/ArrowLaunch"),
    COIN_PICK("env/CoinPick"),
    CRAFTING("env/Crafting"),

    // UI
    GAME_OVER("ui/GameOver"),
    SHOP_BUY("ui/Buy"),
    BTN_CLICK("ui/ButtonClick"),

    // Magic
    FIRE_SPELL_1("magic/Flames"),
    LIGHTNING_1("magic/Lightning1"),
    LIGHTNING_2("magic/Lightning2"),
    LIGHTNING_3("magic/Lightning3"),
    FIREBALL("magic/FireballLaunch"),

    // Enemies
    GHOUL_HIDE("enemies/GhoulHide"),
    GHOUL_REVEAL("enemies/GhoulReveal"),
    GHOUL_DEATH("enemies/GhoulDeath"),
    SKELETON_DEATH_1("enemies/SkeletonDeath"),

    // Lancer
    LANCER_CHARGE("bosses/lancer/LancerCharge"),
    LANCER_CUT_1("bosses/lancer/LancerCut1"),
    LANCER_CUT_2("bosses/lancer/LancerCut2"),
    LANCER_GRUNT_1("bosses/lancer/LancerGrunt1"),
    LANCER_GRUNT_2("bosses/lancer/LancerGrunt2"),
    LANCER_GRUNT_3("bosses/lancer/LancerGrunt3"),
    LANCER_HAH_1("bosses/lancer/LancerHah1"),
    LANCER_HAH_2("bosses/lancer/LancerHah2"),
    LANCER_HAH_3("bosses/lancer/LancerHah3"),
    LANCER_HAH_4("bosses/lancer/LancerHah4"),
    LANCER_METAL_SLASH_1("bosses/lancer/LancerMetalSlash1"),
    LANCER_METAL_SLASH_2("bosses/lancer/LancerMetalSlash2"),
    LANCER_ORB_LAUNCH("bosses/lancer/LancerOrbLaunch"),
    LANCER_SLASH_1("bosses/lancer/LancerSlash1"),
    LANCER_SLASH_2("bosses/lancer/LancerSlash2"),
    LANCER_TRANSFORMING("bosses/lancer/LancerTransforming"),

    // Roric
    RORIC_ARROW_RAIN("bosses/roric/RoricArrowRain", 0.90f),
    RORIC_ARROW_RAIN_THORN_QUAKE("bosses/roric/RoricArrowRainThornQuake", 1.10f),
    RORIC_ARROW_SHOOT_1("bosses/roric/RoricArrowShoot1", 0.85f),
    RORIC_ARROW_SHOOT_2("bosses/roric/RoricArrowShoot2", 0.85f),
    RORIC_BEAM_CHARGE("bosses/roric/RoricBeamCharge", 0.90f),
    RORIC_BEAM_FIRE("bosses/roric/RoricBeamFire", 1.15f),
    RORIC_BLADE_STRIKE_1("bosses/roric/RoricBladeStrike1", 1.00f),
    RORIC_BLADE_STRIKE_2("bosses/roric/RoricBladeStrike2", 1.00f),
    RORIC_CLONE_SHATTER_1("bosses/roric/RoricCloneShatter1", 1.05f),
    RORIC_CLONE_SHATTER_2("bosses/roric/RoricCloneShatter2", 1.05f),
    RORIC_CLONE_SUMMON("bosses/roric/RoricCloneSummon", 0.85f),
    RORIC_FAN_VOLLEY("bosses/roric/RoricFanVolley", 0.95f),
    RORIC_NOVA_SHATTER("bosses/roric/RoricNovaShatter", 1.25f),
    RORIC_ORB_VOLLEY("bosses/roric/RoricOrbVolley", 0.72f),
    RORIC_SNIPER_SHOT("bosses/roric/RoricSniperShot", 1.15f),
    RORIC_TELEPORT("bosses/roric/RoricTeleport", 0.78f),
    RORIC_HAH_1("bosses/roric/RoricHah1", 0.95f),
    RORIC_HAH_2("bosses/roric/RoricHah2", 0.95f),
    RORIC_HMPH_1("bosses/roric/RoricHmph1", 0.95f),
    RORIC_HMPH_2("bosses/roric/RoricHmph2", 0.95f),
    RORIC_HYAH("bosses/roric/RoricHyah", 1.00f),

    // Anita
    ANITA_ATTACK_1("followers/anita/AnitaAttack1"),
    ANITA_ATTACK_2("followers/anita/AnitaAttack2"),
    ANITA_HIT_1("followers/anita/AnitaHit1"),
    ANITA_HIT_2("followers/anita/AnitaHit2"),
    ANITA_KNOCKDOWN("followers/anita/AnitaKnockdown"),
    ANITA_REVIVE("followers/anita/AnitaRevive"),
    ANITA_SLASH_1("followers/anita/AnitaSlash1"),
    ANITA_SLASH_2("followers/anita/AnitaSlash2"),
    ANITA_WIND_SPELL("followers/anita/AnitaWindSpell");

    private static final String PREFIX = "sfx/";
    private final String value;
    private final float gain;

    Sound(String fileName) {
        this(fileName, 1.0f);
    }

    Sound(String fileName, float gain) {
        this.value = PREFIX + fileName;
        this.gain = gain;
    }

    @Override
    public String getValue() {
        return value;
    }

    public float getGain() {
        return gain;
    }
}