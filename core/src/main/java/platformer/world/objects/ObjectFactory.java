package platformer.world.objects;

import platformer.world.objects.environment.*;
import platformer.world.objects.interactables.*;
import platformer.world.levels.metadata.RoomData;
import platformer.world.objects.pickups.Potion;
import platformer.world.objects.traps.*;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

import static platformer.shared.constants.Constants.TILES_SIZE;
import static platformer.shared.constants.Constants.scale;

/**
 * Centralizes instantiation of {@link GameObject} instances from {@link RoomData.ObjectPlacement}.
 */
public final class ObjectFactory {

    private static final Map<ObjType, Function<RoomData.ObjectPlacement, GameObject>> CREATORS = new EnumMap<>(ObjType.class);

    static {
        CREATORS.put(ObjType.HEAL_POTION, op -> new Potion(ObjType.HEAL_POTION, (int) ((op.getX() + 0.5) * TILES_SIZE), op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.STAMINA_POTION, op -> new Potion(ObjType.STAMINA_POTION, (int) ((op.getX() + 0.5) * TILES_SIZE), op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.BOX, op -> new Container(ObjType.BOX, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.BARREL, op -> new Container(ObjType.BARREL, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.ARROW_TRAP_LEFT, op -> new ArrowLauncher(ObjType.ARROW_TRAP_LEFT, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.ARROW_TRAP_RIGHT, op -> new ArrowLauncher(ObjType.ARROW_TRAP_RIGHT, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SHOP, op -> new Shop(ObjType.SHOP, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.BLOCKER, op -> new Blocker(ObjType.BLOCKER, (int) ((op.getX() - 1.75) * TILES_SIZE), (op.getY() - 1) * TILES_SIZE));
        CREATORS.put(ObjType.SAVE_TOTEM, op -> new SaveTotem(ObjType.SAVE_TOTEM, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SMASH_TRAP, op -> new SmashTrap(ObjType.SMASH_TRAP, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.CANDLE, op -> new Candle(ObjType.CANDLE, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.TABLE, op -> new Table(ObjType.TABLE, op.getX() * TILES_SIZE, (op.getY() + 1) * TILES_SIZE));
        CREATORS.put(ObjType.BOARD, ObjectFactory::createBoard);
        CREATORS.put(ObjType.BRICK, op -> new Brick(ObjType.BRICK, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.JUMP_PAD, op -> new JumpPad(ObjType.JUMP_PAD, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SPIKE_UP, op -> new Spike(ObjType.SPIKE_UP, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SPIKE_DOWN, op -> new Spike(ObjType.SPIKE_DOWN, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SPIKE_LEFT, op -> new Spike(ObjType.SPIKE_LEFT, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SPIKE_RIGHT, op -> new Spike(ObjType.SPIKE_RIGHT, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.HERB, op -> new Herb(ObjType.HERB, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.DOOR, ObjectFactory::createDoor);
        CREATORS.put(ObjType.CRUMBLING_PLATFORM, op -> new CrumblingPlatform(op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.PENDULUM_TRAP, op -> new PendulumTrap(op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SPORE_TRAP, op -> new SporeTrap(op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.SAW_TRAP, op -> new SawTrap(op.getX() * TILES_SIZE, op.getY() * TILES_SIZE));
        CREATORS.put(ObjType.WOOD_BARRICADE, op -> new Barricade(ObjType.WOOD_BARRICADE, op.getX() * TILES_SIZE, (op.getY() + 1) * TILES_SIZE));
        CREATORS.put(ObjType.BRIAR_BARRICADE, op -> new Barricade(ObjType.BRIAR_BARRICADE, op.getX() * TILES_SIZE, (op.getY() + 1) * TILES_SIZE));
        CREATORS.put(ObjType.PUZZLE_BRAZIER, op -> new PuzzleBrazier(op.getX() * TILES_SIZE, op.getY() * TILES_SIZE, op.getPuzzleId(), op.getPuzzleOrder() != null ? op.getPuzzleOrder() : 1, Boolean.TRUE.equals(op.getRequireNight()), op.getRewardFlag()));
    }

    private ObjectFactory() {}

    /**
     * Creates a configured {@link GameObject} for the given type and placement, or null for pooled fluids handled by Level.
     */
    public static GameObject create(ObjType type, RoomData.ObjectPlacement op) {
        Function<RoomData.ObjectPlacement, GameObject> creator = CREATORS.get(type);
        if (creator == null) return null;
        GameObject obj = creator.apply(op);
        if (obj != null) {
            if (op.getOffsetX() != null && obj.getHitBox() != null) {
                obj.getHitBox().x += scale(op.getOffsetX());
            }
            if (op.getOffsetY() != null && obj.getHitBox() != null) {
                obj.getHitBox().y += scale(op.getOffsetY());
            }
            obj.setSpawnConditions(op.getRequiredFlag(), op.getExcludeFlag(), op.getExcludeQuestActive());
        }
        return obj;
    }

    private static GameObject createBoard(RoomData.ObjectPlacement op) {
        Board board = new Board(ObjType.BOARD, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE);
        if (op.getDialogueId() != null) board.setDialogueKey(op.getDialogueId());
        if (op.getPromptLabel() != null) board.setPromptLabel(op.getPromptLabel());
        if (op.getInvisible() != null) board.setInvisible(op.getInvisible());
        return board;
    }

    private static GameObject createDoor(RoomData.ObjectPlacement op) {
        String dest = (op.getDestination() != null && !op.getDestination().isBlank()) ? op.getDestination() : "exit";
        return new Door(ObjType.DOOR, op.getX() * TILES_SIZE, op.getY() * TILES_SIZE, dest);
    }
}