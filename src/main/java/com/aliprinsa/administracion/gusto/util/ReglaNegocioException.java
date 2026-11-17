package main.java.com.aliprinsa.administracion.gusto.util;

/**
 * Error que el USUARIO puede corregir: su mensaje se muestra tal cual.
 * Extiende IllegalArgumentException para que los catch existentes sigan funcionando.
 */
public class ReglaNegocioException extends IllegalArgumentException {
    public ReglaNegocioException(String mensaje) {
        super(mensaje);
    }
}