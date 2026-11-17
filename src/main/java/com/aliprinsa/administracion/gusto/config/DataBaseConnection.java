package main.java.com.aliprinsa.administracion.gusto.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Singleton: UNA sola conexion, usada UNICAMENTE desde un hilo dedicado ("gusto-bd").
 * Todo acceso a la BD se envia como tarea con ejecutar(...) o transaccion(...).
 * Nadie recibe la Connection para guardarla: solo la ve dentro de la tarea.
 */
public final class DataBaseConnection {

    /** Tarea que devuelve un valor (consultas). */
    @FunctionalInterface
    public interface TareaBD<T> {
        T ejecutar(Connection c) throws SQLException;
    }

    /** Tarea sin valor de retorno (INSERT, UPDATE, DELETE). */
    @FunctionalInterface
    public interface AccionBD {
        void ejecutar(Connection c) throws SQLException;
    }

    /**
     * Si la conexion estuvo inactiva mas de esto, se verifica con isValid antes de usarla.
     * 2 s: cubre un reinicio de MySQL entre clic y clic, y las llamadas anidadas dentro de
     * una misma transaccion (milisegundos entre una y otra) no generan pings de mas.
     */
    private static final long REVALIDAR_TRAS_NANOS = TimeUnit.SECONDS.toNanos(2);

    private static volatile Thread hiloBd;

    private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gusto-bd");
        t.setDaemon(true);
        hiloBd = t;
        return t;
    });

    // Estos dos campos solo se tocan desde el hilo gusto-bd: no necesitan synchronized.
    private static Connection conn;
    private static long ultimoUso;

    private DataBaseConnection() { }

    // ---------- API publica ----------

    /** Consulta o tarea simple (autocommit). Espera el resultado. */
    public static <T> T ejecutar(TareaBD<T> tarea) throws SQLException {
        if (Thread.currentThread() == hiloBd) {
            return correr(tarea);                       // llamada anidada: no se bloquea a si mismo
        }
        Future<T> futuro = HILO.submit(() -> correr(tarea));
        try {
            return futuro.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Operación interrumpida", e);
        } catch (ExecutionException e) {
            Throwable causa = e.getCause();
            if (causa instanceof SQLException se) throw se;
            if (causa instanceof RuntimeException re) throw re;   // reglas de negocio, etc.
            if (causa instanceof Error er) throw er;
            throw new SQLException(causa);
        }
    }

    public static void ejecutarSinResultado(AccionBD accion) throws SQLException {
        ejecutar(c -> {
            accion.ejecutar(c);
            return null;
        });
    }

    /**
     * Todo o nada: commit si la tarea termina bien, rollback si lanza CUALQUIER excepcion
     * o error. Siempre deja la conexion en autocommit=true al terminar.
     * Si ya hay una transaccion abierta (llamada anidada), se une a ella: el commit o el
     * rollback lo decide la transaccion externa.
     */
    public static <T> T transaccion(TareaBD<T> tarea) throws SQLException {
        return ejecutar(c -> {
            if (!c.getAutoCommit()) {
                return tarea.ejecutar(c);               // ya hay transaccion abierta: unirse a ella
            }
            c.setAutoCommit(false);
            try {
                T resultado = tarea.ejecutar(c);
                c.commit();
                return resultado;
            } catch (Throwable e) {                     // incluye Error, para no hacer commit por accidente
                try {
                    c.rollback();
                } catch (SQLException ex) {
                    e.addSuppressed(ex);
                }
                throw e;
            } finally {
                try {
                    c.setAutoCommit(true);
                } catch (SQLException ex) {
                    descartar();                        // conexion inservible: la proxima vez se recrea
                }
            }
        });
    }

    public static void transaccionSinResultado(AccionBD accion) throws SQLException {
        transaccion(c -> {
            accion.ejecutar(c);
            return null;
        });
    }

    /** Llamar al cerrar la app (MainApp.stop), DESPUES de TareasBD.cerrar(). */
    public static void cerrar() {
        if (HILO.isShutdown()) return;
        HILO.execute(DataBaseConnection::descartar);
        HILO.shutdown();
    }

    // ---------- Internos (solo hilo gusto-bd) ----------

    private static <T> T correr(TareaBD<T> tarea) throws SQLException {
        Connection c = obtener();
        try {
            return tarea.ejecutar(c);
        } catch (SQLException e) {
            if (esErrorDeConexion(e)) descartar();      // fuerza reconexion limpia en la siguiente tarea
            throw e;
        } finally {
            ultimoUso = System.nanoTime();
        }
    }

    private static Connection obtener() throws SQLException {
        boolean revisar = conn != null && (System.nanoTime() - ultimoUso) > REVALIDAR_TRAS_NANOS;
        if (conn == null || conn.isClosed() || (revisar && !conn.isValid(2))) {
            descartar();
            conn = DriverManager.getConnection(
                    Credentials.URL_DB, Credentials.USER_DB, Credentials.PASS_DB);
        }
        return conn;
    }

    private static void descartar() {
        if (conn != null) {
            try { conn.close(); } catch (SQLException ignorar) { }
            conn = null;
        }
    }

    private static boolean esErrorDeConexion(SQLException e) {
        for (Throwable x = e; x != null; x = x.getCause()) {
            if (x instanceof SQLException se && se.getSQLState() != null
                    && se.getSQLState().startsWith("08")) {
                return true;
            }
        }
        return false;
    }
}