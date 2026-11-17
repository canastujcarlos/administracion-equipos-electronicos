package main.java.com.aliprinsa.administracion.gusto.util;

import java.sql.SQLException;
import main.java.com.aliprinsa.administracion.gusto.repository.AuthRepository;

/**
 * Reglas de permisos de la aplicacion.
 *   Administrador: puede todo (crear, editar, dar de baja, asignar, gestionar usuarios).
 *   Consultor:     solo consulta (ver y exportar). No puede modificar nada.
 *
 * Se valida en los services (no solo ocultando botones en pantalla), de modo que ninguna
 * pantalla, presente o futura, pueda saltarse la regla.
 */
public final class Permisos {

    private Permisos() { }

    /** Lanza ReglaNegocioException (mensaje listo para el usuario) si no es administrador. */
    public static void exigirAdmin() {
        if (!SesionActual.haySesion()) {
            throw new ReglaNegocioException("Tu sesión no está activa. Inicia sesión de nuevo.");
        }
        String rol;
        try {
            rol = new AuthRepository().rolVigente(SesionActual.getUsername());
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo verificar el rol del usuario.", e);
        }
        if (rol == null) {
            throw new ReglaNegocioException("Tu cuenta fue desactivada. Cierra sesión e inicia de nuevo.");
        }
        if (!"Administrador".equals(rol)) {
            throw new ReglaNegocioException(
                    "No tienes permiso para realizar esta acción. Solo un administrador puede hacerlo.");
        }
    }

    /** Para mostrar u ocultar botones en pantalla. */
    public static boolean puedeModificar() {
        return SesionActual.haySesion() && SesionActual.esAdministrador();
    }
}