package main.java.com.aliprinsa.administracion.gusto.model;

import java.time.LocalDate;

/** Teléfono con su responsable vigente (si lo tiene). asignacionId/empleadoId son null si está disponible. */
public record Telefono(int id, String imei, int marcaId, String marca, String numero, int capacidadGb,
                       Integer asignacionId, Integer empleadoId, String empleado, LocalDate fechaAsignacion) {

    public boolean asignado() {
        return asignacionId != null;
    }
}