package main.java.com.aliprinsa.administracion.gusto.model;

import java.time.LocalDate;

/**
 * Teléfono. imei, marca y capacidad son opcionales (los teléfonos importados no los traen).
 * 'responsable' es texto libre (personas de otras empresas); 'empleado' es el empleado interno con asignación vigente.
 */
public record Telefono(int id, String imei, Integer marcaId, String marca, String numero, Integer capacidadGb,
                       String sim, Integer proyectoId, String proyecto, String responsable,
                       Integer asignacionId, Integer empleadoId, String empleado, LocalDate fechaAsignacion) {

    /** true solo si tiene asignación vigente a un empleado interno. */
    public boolean asignado() {
        return asignacionId != null;
    }

        /** Empleado interno vigente; si no hay, el responsable en texto; si tampoco, null (disponible). */
    public String responsableMostrado() {
        return empleado != null ? empleado : responsable;
    }

    /** Fecha estimada de renovación: 2 años después del inicio de la asignación vigente. */
    public LocalDate renovacion() {
        return fechaAsignacion == null ? null : fechaAsignacion.plusYears(2);
    }
}
