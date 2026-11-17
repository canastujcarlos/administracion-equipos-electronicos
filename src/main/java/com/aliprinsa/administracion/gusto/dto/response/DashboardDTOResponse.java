package main.java.com.aliprinsa.administracion.gusto.dto.response;

import java.util.Map;

/**
 * Resumen del Dashboard. Cubre las tres secciones del inventario:
 * Computadoras (Laptop/Desktop), Dispositivos (todo lo demas) y Telefonos.
 * Los telefonos no tienen estado funcional ni garantia, por eso solo entran al total,
 * a "sin responsable" y a la grafica por tipo.
 */
public class DashboardDTOResponse {

    private final int totalEquipos;          // computadoras + dispositivos + telefonos
    private final int totalComputadoras;
    private final int totalDispositivos;
    private final int totalTelefonos;
    private final int operativos;            // computadoras + dispositivos
    private final int garantiasPorVencer;    // computadoras + dispositivos
    private final int sinAsignar;            // las tres secciones
    private final Map<String, Integer> porEstado;   // computadoras + dispositivos
    private final Map<String, Integer> porTipo;     // tipos de computadora, de dispositivo y "Teléfonos"

    public DashboardDTOResponse(int totalComputadoras, int totalDispositivos, int totalTelefonos,
                                int operativos, int garantiasPorVencer, int sinAsignar,
                                Map<String, Integer> porEstado, Map<String, Integer> porTipo) {
        this.totalComputadoras = totalComputadoras;
        this.totalDispositivos = totalDispositivos;
        this.totalTelefonos = totalTelefonos;
        this.totalEquipos = totalComputadoras + totalDispositivos + totalTelefonos;
        this.operativos = operativos;
        this.garantiasPorVencer = garantiasPorVencer;
        this.sinAsignar = sinAsignar;
        this.porEstado = porEstado;
        this.porTipo = porTipo;
    }

    public int getTotalEquipos() { return totalEquipos; }
    public int getTotalComputadoras() { return totalComputadoras; }
    public int getTotalDispositivos() { return totalDispositivos; }
    public int getTotalTelefonos() { return totalTelefonos; }
    public int getOperativos() { return operativos; }
    public int getGarantiasPorVencer() { return garantiasPorVencer; }
    public int getSinAsignar() { return sinAsignar; }
    public Map<String, Integer> getPorEstado() { return porEstado; }
    public Map<String, Integer> getPorTipo() { return porTipo; }
}