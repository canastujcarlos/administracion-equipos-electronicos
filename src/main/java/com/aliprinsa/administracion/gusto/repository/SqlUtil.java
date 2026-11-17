package main.java.com.aliprinsa.administracion.gusto.repository;

/** Utilidades para armar filtros de busqueda de forma segura. */
final class SqlUtil {

    private static final int MAX_BUSQUEDA = 100;

    private SqlUtil() { }

    /**
     * Prepara un texto de busqueda para usarlo como parametro de LIKE.
     * Escapa \ % _ para que el usuario no pueda usarlos como comodines, y limita el largo.
     * (La proteccion contra inyeccion SQL la da PreparedStatement; esto evita busquedas
     * abusivas y resultados inesperados.)
     */
    static String like(String texto) {
        String t = texto.trim();
        if (t.length() > MAX_BUSQUEDA) t = t.substring(0, MAX_BUSQUEDA);
        t = t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + t + "%";
    }
}