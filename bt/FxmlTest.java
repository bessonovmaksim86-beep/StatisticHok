import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.stage.Stage;

/** Проверка загрузки FXML (проверяет и fx:controller.initialize()). */
public class FxmlTest extends Application {
    @Override public void start(Stage s) throws Exception {
        for (String f : getParameters().getRaw()) {
            try {
                FXMLLoader l = new FXMLLoader(FxmlTest.class.getResource(f));
                long t0 = System.currentTimeMillis();
                Parent root = l.load();
                Object c = l.getController();
                int kids = (root instanceof javafx.scene.layout.Pane p) ? p.getChildrenUnmodifiable().size()
                        : (root instanceof javafx.scene.control.ScrollPane sp && sp.getContent() instanceof Parent pp) ? pp.getChildrenUnmodifiable().size() : -1;
                System.out.println("OK  " + f + " -> " + root.getClass().getSimpleName()
                        + ", контроллер=" + (c == null ? "нет" : c.getClass().getSimpleName())
                        + ", детей=" + kids
                        + ", " + (System.currentTimeMillis() - t0) + " мс");
            } catch (Throwable e) {
                System.out.println("FAIL " + f + " -> " + e);
                Throwable cause = e.getCause();
                while (cause != null) { System.out.println("   из-за: " + cause); cause = cause.getCause(); }
            }
        }
        Platform.exit();
    }
    public static void main(String[] a) { launch(a); }
}
