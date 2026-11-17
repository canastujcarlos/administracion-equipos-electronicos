package main.java.com.aliprinsa.administracion.gusto.util;

import java.io.File;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import javafx.application.Platform;
import javafx.scene.control.Alert;

public final class ManejadorErrores {

    private static final Logger LOG = Logger.getLogger("gusto");
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("MMdd-HHmmss");

    static {
        try {
            File dir = new File(System.getProperty("user.home"), "gusto-logs");
            dir.mkdirs();
            FileHandler fh = new FileHandler(new File(dir, "gusto.log").getPath(), 1_000_000, 3, true);
            fh.setFormatter(new SimpleFormatter());
            LOG.addHandler(fh);
            LOG.setUseParentHandlers(false); // evita que salga por consola
        } catch (Exception ignorar) {
            // la app sigue funcionando
        }
    }

    private ManejadorErrores() { }

    public static String mensajeParaUsuario(Throwable t) {
        // 1) Reglas de negocio: mensaje propio, ya es seguro por diseño.
        //    Si traen una causa tecnica (p. ej. un IOException), se deja constancia en el log.
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof ReglaNegocioException) {
                if (x.getCause() != null) {
                    LOG.log(Level.WARNING, "Regla de negocio con causa técnica", x);
                }
                return x.getMessage();
            }
        }

        // 2) Duplicados / integridad: esperables, se registran como aviso y sin codigo
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof SQLIntegrityConstraintViolationException) {
                LOG.log(Level.WARNING, "Violación de integridad", x);
                return "Ya existe un registro con esos datos, o está relacionado con otros registros.";
            }
        }

        // 3) Cualquier otra cosa: se registra completo y al usuario solo un código
        String codigo = "E-" + LocalDateTime.now().format(FMT) + "-"
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        LOG.log(Level.SEVERE, "Error " + codigo + " | tipo=" + clasificar(t), t);

        return "No se pudo completar la operación (código " + codigo
                + "). Inténtalo de nuevo; si persiste, contacta a Sistemas con este código.";
    }

    /** Solo para el log interno, nunca para el usuario. */
    private static String clasificar(Throwable t) {
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof SQLException se) {
                String st = se.getSQLState();
                if (st != null && st.startsWith("08")) return "BD_SIN_CONEXION";
                return "BD_ERROR_SQL";
            }
        }
        return "INESPERADO";
    }

    public static void mostrar(String titulo, Throwable t) {
        String msg = mensajeParaUsuario(t);
        Runnable r = () -> {
            Alert a = new Alert(Alert.AlertType.ERROR, msg);
            a.setHeaderText(titulo);
            a.showAndWait();
        };
        if (Platform.isFxApplicationThread()) r.run(); else Platform.runLater(r);
    }

    public static void instalarGlobal() {
        Thread.setDefaultUncaughtExceptionHandler((hilo, ex) -> mostrar("Error inesperado", ex));
    }
}