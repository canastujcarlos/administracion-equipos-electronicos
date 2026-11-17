package main.java.com.aliprinsa.administracion.gusto;

import java.net.URL;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.config.Credentials;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SceneManager;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) {
        // 1) Cualquier error no capturado en un hilo pasa por ManejadorErrores (log + código).
        ManejadorErrores.instalarGlobal();

        // 2) Si falta la configuración de la BD, avisar de inmediato y claro (no al primer login).
        if (!configuracionBdValida()) {
            Platform.exit();
            return;
        }

        try {
            // El icono es decorativo: si falta, la app arranca igual.
            URL iconURL = getClass().getResource(
                    "/main/resources/images/icono-administracion-equipos.png");
            if (iconURL != null) {
                stage.getIcons().add(new Image(iconURL.toExternalForm()));
            }

            SceneManager sceneManager = new SceneManager(stage);
            sceneManager.showLoginView();
            stage.show();
        } catch (Exception e) {
            ManejadorErrores.mostrar("No se pudo iniciar la aplicación", e);
            Platform.exit();
        }
    }

    /**
     * Credentials lee las variables de entorno GUSTO_DB_* al cargarse. Si falta alguna,
     * lanza ReglaNegocioException dentro de un ExceptionInInitializerError; ManejadorErrores
     * encuentra esa causa y muestra su mensaje ("Falta la variable de entorno ...").
     */
    private boolean configuracionBdValida() {
        try {
            Credentials.URL_DB.length();   // fuerza la carga de la clase
            return true;
        } catch (Throwable t) {
            ManejadorErrores.mostrar("Configuración incompleta", t);
            return false;
        }
    }

    /** Se ejecuta al cerrar la ventana: primero las tareas en curso, luego la conexión. */
    @Override
    public void stop() {
        TareasBD.cerrar();
        DataBaseConnection.cerrar();
    }

    public static void main(String[] args) {
        launch(args);
    }
}