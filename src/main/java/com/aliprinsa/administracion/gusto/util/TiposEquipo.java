package main.java.com.aliprinsa.administracion.gusto.util;

import java.util.Locale;
import java.util.Set;

/**
 * Regla de negocio unica: que tipos son "Computadoras" (la seccion Computadoras
 * solo maneja Laptop y Desktop) y, por lo mismo, llevan "Datos de computo"
 * (CPU, RAM, disco, SO...). Lo usan el formulario, los listados, los selectores
 * de Asignaciones/Mantenimientos y el exportador a Excel.
 * Todo lo que no sea computadora (impresoras, monitores, tablets...) va en Dispositivos.
 * Si la empresa agrega o quita un tipo, se cambia solo aqui.
 */
public final class TiposEquipo {

    private static final Set<String> CON_COMPUTO = Set.of("laptop", "desktop");

    /**
     * Mismo conjunto, listo para usarse en SQL: "AND te.nombre IN " + TiposEquipo.SQL_IN.
     * Es una constante fija (nunca viene del usuario), asi que no hay riesgo de inyeccion.
     * MySQL compara sin distinguir mayusculas, igual que requiereComputo().
     */
    public static final String SQL_IN = "('Laptop', 'Desktop')";

    private TiposEquipo() { }

    public static boolean requiereComputo(String tipo) {
        return tipo != null && CON_COMPUTO.contains(tipo.trim().toLowerCase(Locale.ROOT));
    }
}