package main.java.com.aliprinsa.administracion.gusto.model;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;


/** Datos de la importación masiva de teléfonos desde Excel. */
public final class ImportacionTelefonos {

    private ImportacionTelefonos() {}

    /** Una fila válida del Excel. 'fila' es el número de fila en Excel (para mensajes de error). */
    public record Fila(int fila, String numero, String sim, String responsable, String proyecto) {}

    public record Resultado(int creados, int actualizados, Integer loteId, List<String> errores) {
        public boolean conErrores() { return !errores.isEmpty(); }
    }

    /** Un lote de importación ya registrado (para elegir cuál revertir). */
    public record LoteImportacion(int id, LocalDateTime fechaHora, String archivo,
                                   int creados, int actualizados, boolean revertido) {
        @Override public String toString() {
            return fechaHora + (archivo != null ? " – " + archivo : "")
                    + " (" + creados + " creado(s), " + actualizados + " actualizado(s))";
        }
    }

    public record ResultadoReversion(int eliminados, int restaurados, List<String> errores) {
        public boolean conErrores() { return !errores.isEmpty(); }
    }

    /** Minúsculas, sin tildes y sin espacios repetidos: para comparar textos. */
    public static String normalizar(String texto) {
        if (texto == null) return "";
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * true si el responsable es la marca de la empresa para "sin dueño": empieza con S/ASIGNAR,
     * SIN ASIGNAR o SINASIGNAR (admite notas después, como "S/ASIGNAR / EX FRITO").
     */
    public static boolean esSinAsignar(String texto) {
        if (texto == null) return false;
        String t = normalizar(texto).replace(" ", "");
        return t.startsWith("s/asignar") || t.startsWith("sinasignar");
    }

    /** Clave para comparar números: solo dígitos; +502 / 502 al inicio se ignora (11 dígitos -> últimos 8). */
    public static String clave(String numero) {
        if (numero == null) return "";
        String d = numero.replaceAll("\\D", "");
        return (d.length() == 11 && d.startsWith("502")) ? d.substring(3) : d;
    }
}