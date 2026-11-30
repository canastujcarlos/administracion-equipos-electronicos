package main.java.com.aliprinsa.administracion.gusto.config;

import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Datos de conexion a la base de datos, leidos de VARIABLES DE ENTORNO.
 * Ya no hay usuario ni contrasena escritos en el codigo.
 *
 *   GUSTO_DB_USER   (obligatoria)  usuario de MySQL de la aplicacion
 *   GUSTO_DB_PASS   (obligatoria)  contrasena de ese usuario
 *   GUSTO_DB_HOST   (opcional)     por defecto: localhost
 *   GUSTO_DB_PORT   (opcional)     por defecto: 3306
 *   GUSTO_DB_NAME   (opcional)     por defecto: administracion_equipos_electronicos
 *
 * Los nombres URL_DB, USER_DB y PASS_DB se mantienen para no tocar DataBaseConnection.
 *
 * Timeouts: connectTimeout (5 s) evita que la app se quede esperando si el servidor no
 * responde; socketTimeout (30 s) corta consultas colgadas. Como solo hay un hilo de BD,
 * una consulta colgada bloquearia toda la app. Sube socketTimeout si tienes consultas largas.
 */
public final class Credentials {

    public static final String URL_DB;
    public static final String USER_DB;
    public static final String PASS_DB;

    static {
        String host = opcional("GUSTO_DB_HOST", "localhost");
        String puerto = opcional("GUSTO_DB_PORT", "3306");
        String bd = opcional("GUSTO_DB_NAME", "administracion_equipos_electronicos");

        URL_DB = "jdbc:mysql://" + host + ":" + puerto + "/" + bd
                + "?connectTimeout=5000&socketTimeout=30000";
        USER_DB = obligatoria("GUSTO_DB_USER");
        PASS_DB = obligatoria("GUSTO_DB_PASS");
    }

    private Credentials() {
    }

    private static String opcional(String nombre, String porDefecto) {
        String v = System.getenv(nombre);
        return (v == null || v.isBlank()) ? porDefecto : v.trim();
    }

    private static String obligatoria(String nombre) {
        String v = System.getenv(nombre);
        if (v == null || v.isBlank()) {
            throw new ReglaNegocioException("Falta la variable de entorno " + nombre
                    + ". Configúrala y vuelve a abrir la aplicación.");
        }
        return v;   // sin trim: una contraseña puede llevar espacios
    }
}