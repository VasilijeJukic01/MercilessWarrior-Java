package platformer.platform.launcher.controller;

import javafx.application.Platform;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.TextInputDialog;
import platformer.engine.AppCore;
import platformer.engine.core.TokenStorage;
import platformer.engine.core.config.GameLaunchConfig;
import platformer.engine.core.loading.LoadingProgressTracker;
import platformer.engine.core.config.GameMode;
import platformer.platform.launcher.view.LoadingView;
import platformer.platform.service.rest.client.GameServiceClient;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;

/**
 * Controller for handling loading processes and game initialization logic.
 */
public class LoadingController {

    private final LoadingView view;
    private final String playerName;
    private final String password;
    private final boolean enableCheats;
    private final boolean fullScreen;

    public LoadingController(LoadingView view, String playerName, String password, boolean enableCheats, boolean fullScreen) {
        this.view = view;
        this.playerName = playerName;
        this.password = password;
        this.enableCheats = enableCheats;
        this.fullScreen = fullScreen;
    }

    /**
     * Starts the game loading process in a background thread
     */
    public void startLoadingProcess() {
        LoadingProgressTracker.getInstance().update(0.0, "Authenticating...");

        Thread gameThread = new Thread(() -> {
            try {
                GameServiceClient client = new GameServiceClient();
                boolean loggedIn = client.loginAndStoreToken(playerName, password);
                String authToken = loggedIn ? TokenStorage.getInstance().getToken() : null;

                final GameMode[] selectedMode = {GameMode.SINGLE_PLAYER};
                @SuppressWarnings("unchecked")
                final Optional<String>[] sessionId = new Optional[]{Optional.empty()};

                if (loggedIn) {
                    CountDownLatch latch = new CountDownLatch(1);
                    Platform.runLater(() -> {
                        try {
                            ChoiceDialog<String> modeDialog = new ChoiceDialog<>("Single Player", "Single Player", "Host Multiplayer", "Join Multiplayer");
                            modeDialog.setTitle("Merciless Warrior");
                            modeDialog.setHeaderText("Select Game Mode");
                            modeDialog.setContentText("Mode:");

                            String chosen = modeDialog.showAndWait().orElse("Single Player");
                            switch (chosen) {
                                case "Host Multiplayer" -> selectedMode[0] = GameMode.MULTIPLAYER_HOST;
                                case "Join Multiplayer" -> {
                                    selectedMode[0] = GameMode.MULTIPLAYER_CLIENT;
                                    TextInputDialog idDialog = new TextInputDialog();
                                    idDialog.setTitle("Join Multiplayer");
                                    idDialog.setHeaderText("Enter Session ID to Join:");
                                    sessionId[0] = idDialog.showAndWait().filter(s -> !s.isBlank());
                                }
                                default -> selectedMode[0] = GameMode.SINGLE_PLAYER;
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                    latch.await();
                }

                float scale = Float.parseFloat(System.getProperty("game.scale", "1.5"));
                GameLaunchConfig config = new GameLaunchConfig(playerName, authToken, selectedMode[0], sessionId[0], enableCheats, fullScreen, scale);
                LoadingProgressTracker.getInstance().update(0.1, "Initializing game engine");
                AppCore.startGame(config, this::closeLoadingViewSync);
            } catch (Exception e) {
                Platform.runLater(() ->
                        LoadingProgressTracker.getInstance().update(0.0, "Error starting game: " + e.getMessage())
                );
            }
        }, "MW-Bootstrap");
        gameThread.start();
    }

    private void closeLoadingViewSync() {
        CountDownLatch closeLatch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                view.closeView();
            } finally {
                closeLatch.countDown();
            }
        });
        try {
            closeLatch.await();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}