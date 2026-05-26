package icq.client;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ClientApp extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/icq/client/client-view.fxml"));
        Parent root = loader.load();

        Scene scene = new Scene(root, 1320, 820);
        var themeCss = getClass().getResource("/css/theme.css");
        if (themeCss != null) {
            scene.getStylesheets().add(themeCss.toExternalForm());
        }
        bindUiScale(root, scene);

        ClientController controller = loader.getController();
        controller.setStage(stage);

        stage.setTitle("ICQ Neo Client");
        stage.setScene(scene);
        stage.setMinWidth(1080);
        stage.setMinHeight(680);
        stage.show();
    }

    private static void bindUiScale(Parent root, Scene scene) {
        Runnable update = () -> {
            double scale = Math.max(1.0, Math.min(scene.getWidth() / 1320.0, scene.getHeight() / 820.0));
            root.setStyle(String.format("-fx-font-size: %.1fpx;", 13.5 * scale));
        };
        scene.widthProperty().addListener((obs, oldW, newW) -> update.run());
        scene.heightProperty().addListener((obs, oldH, newH) -> update.run());
        Platform.runLater(update);
    }
}
