package platformer.engine.event.handlers;

import platformer.engine.audio.Audio;
import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.events.combat.BossDefeatedEvent;
import platformer.engine.event.events.combat.EnemyDefeatedEvent;
import platformer.engine.event.events.combat.FightInitiatedEvent;
import platformer.gameplay.entities.enemies.EnemyType;
import platformer.world.objects.GameObject;

public class GameFlowEventHandler {

    private final GameContext context;

    public GameFlowEventHandler(GameContext context) {
        this.context = context;
    }

    /**
     * Listens for the start of a major fight and triggers the appropriate level transition.
     *
     * @param event The event containing the ID of the boss.
     */
    public void onFightInitiated(FightInitiatedEvent event) {
        if (event.bossId().equals("RORIC")) startRoricFight();
    }

    /**
     * Handles the event when a boss is defeated.
     *
     * @param event The event containing the defeated boss.
     */
    public void onBossDefeated(BossDefeatedEvent event) {
        if (event.boss().getEnemyType() == EnemyType.RORIC) {
            context.getWorldMemoryManager().addFlag("RORIC_DEFEATED");
            returnFromArena();
        }
    }

    /**
     * Restores the room's soundtrack once the last boss in a non-arena room is defeated.
     */
    public void onEnemyDefeated(EnemyDefeatedEvent event) {
        if (event.defeatedEnemy().isBoss() && !context.getLevelManager().isInArena() && !context.getEnemyManager().hasAliveBoss()) {
            context.getWorldTransitionCoordinator().syncCurrentRoomAudio();
        }
    }

    private void startRoricFight() {
        if (context.getObjectManager().getIntersection() instanceof GameObject obj) {
            obj.setAlive(false);
        }
        context.getWorldTransitionCoordinator().enterArena();
    }

    private void returnFromArena() {
        Logger.getInstance().notify("Roric defeated! Returning to the main world.", Message.INFORMATION);
        Audio.getInstance().getAudioPlayer().setLevelSong();

        int spawnId = Framework.getInstance().getAccount().getSpawn();
        context.getWorldTransitionCoordinator().exitArena(spawnId);
    }
}