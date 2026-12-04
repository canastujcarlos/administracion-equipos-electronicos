package main.java.com.aliprinsa.administracion.gusto.model;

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
        String observaciones,
        String responsable,             // solo lectura: asignación vigente
        Integer asignacionId,           // solo lectura: null si no tiene responsable
        Integer empleadoId) {           // solo lectura

    public boolean asignado() {
        return asignacionId != null;
    }
}