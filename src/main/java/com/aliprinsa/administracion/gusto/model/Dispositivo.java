package main.java.com.aliprinsa.administracion.gusto.model;

import java.time.LocalDate;

/**
 * Dispositivo del inventario (monitores, impresoras, lectores, cámaras, etc.; no cables, no PC).
 * Los textos (tipo, marca, sede, estados, responsable...) solo se llenan al LEER;
 * al guardar se usan los ids (y sede/ubicación como texto, que el repository resuelve).
 * El ORDEN de los campos es el que usa DispositivoFormController al construirlo.
 */
public record Dispositivo(
        Integer id,                     // null = alta
        String codigoInventario,
        int tipoId, String tipo,
        int marcaId, String marca,
        String modelo,
        String numeroSerie,
        String ipAddress,
        Integer ubicacionId, String ubicacion,
        String sede,                    // sale de la ubicación
        int estadoFisicoId, String estadoFisico,
        int estadoFuncionalId, String estadoFuncional,
        boolean requiereAtencion,
        LocalDate fechaCompra,
        LocalDate garantiaHasta,
        String observaciones,
        String responsable,             // solo lectura: asignación vigente
        Integer asignacionId,           // solo lectura: null si no tiene responsable
        Integer empleadoId) {           // solo lectura

    public boolean asignado() {
        return asignacionId != null;
    }
}