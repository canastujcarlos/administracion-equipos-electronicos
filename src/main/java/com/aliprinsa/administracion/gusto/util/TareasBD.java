package main.java.com.aliprinsa.administracion.gusto.util;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javafx.concurrent.Task;

/**
 * Un unico hilo de trabajo para TODAS las tareas de base de datos de la app.
 *
 * - Las consultas y escrituras se ejecutan en orden, una a la vez: no pueden pisarse entre si.
 * - Se reutiliza el mismo hilo (antes se creaba un Thread nuevo por cada clic o filtro).
 * - Es daemon: no impide que el programa termine al cerrar la ventana.
 * - Si la tarea falla y el controller no puso su propio setOnFailed, se muestra el error
 *   con ManejadorErrores (antes un Task sin setOnFailed se tragaba la excepcion en silencio).
 *
 * Uso:  TareasBD.ejecutar(task);                      // titulo de alerta generico
 *       TareasBD.ejecutar(task, "Error al guardar");  // con titulo propio
 *
 * Al cerrar la app (MainApp.stop): primero TareasBD.cerrar() y despues DataBaseConnection.cerrar().
 */
public final class TareasBD {

    private static final ExecutorService EJECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bd-worker");
        t.setDaemon(true);
        return t;
    });

    private TareasBD() { }

    public static void ejecutar(Task<?> tarea) {
        ejecutar(tarea, "Error");
    }

    public static void ejecutar(Task<?> tarea, String tituloError) {
        if (tarea.getOnFailed() == null) {
            tarea.setOnFailed(e -> ManejadorErrores.mostrar(tituloError, tarea.getException()));
        }
        EJECUTOR.execute(tarea);
    }

    /** Deja terminar las tareas en curso (hasta 5 s) y cierra el hilo. */
    public static void cerrar() {
        EJECUTOR.shutdown();
        try {
            if (!EJECUTOR.awaitTermination(5, TimeUnit.SECONDS)) {
                EJECUTOR.shutdownNow();
            }
        } catch (InterruptedException e) {
            EJECUTOR.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}