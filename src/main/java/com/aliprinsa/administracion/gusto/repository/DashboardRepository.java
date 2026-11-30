package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.dto.response.DashboardDTOResponse;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

/**
 * Cuenta las tres secciones del inventario: Computadoras (tabla equipos, solo Laptop/Desktop),
 * Dispositivos y Telefonos. Todo se arma en UNA conexion (DataBaseConnection.ejecutar).
 * Las tablas/columnas que se concatenan son constantes del codigo, nunca datos del usuario.
 */
public class DashboardRepository {

    /** Contadores de una seccion con estado funcional. Las bajas no cuentan como "sin asignar" ni en garantias. */
    private static String sqlContadores(String tabla, String tablaAsignaciones, String columnaFk,
                                        String joinExtra, String whereExtra) {
        return "SELECT COUNT(*) AS total, "
             + "       COALESCE(SUM(efu.codigo = 'OPERATIVO'), 0) AS operativos, "
             
             + "       COALESCE(SUM(efu.codigo <> 'BAJA' "
             + "                    AND NOT EXISTS (SELECT 1 FROM " + tablaAsignaciones + " a "
             + "                                    WHERE a." + columnaFk + " = x.id AND a.fecha_fin IS NULL)), 0) AS sin_asignar "
             + "FROM " + tabla + " x "
             + "JOIN estados_funcionales efu ON efu.id = x.estado_funcional_id "
             + joinExtra
             + "WHERE x.eliminado = 0 " + whereExtra;
    }

    private static final String SQL_COMPUTADORAS = sqlContadores(
            "equipos", "asignaciones", "equipo_id",
            "JOIN tipos_equipo t ON t.id = x.tipo_equipo_id ",
            "AND t.nombre IN " + TiposEquipo.SQL_IN);

    private static final String SQL_DISPOSITIVOS = sqlContadores(
            "dispositivos", "asignaciones_dispositivo", "dispositivo_id", "", "");

        /**
     * Los telefonos no tienen estado ni garantia: solo total y sin asignar.
     * Sin asignar = sin asignacion vigente Y sin responsable real (vacio o "S/ASIGNAR...").
     * Misma regla que el filtro de la lista de Telefonos.
     */
    private static final String SQL_TELEFONOS =
          "SELECT COUNT(*) AS total, "
        + "       COALESCE(SUM(NOT EXISTS (SELECT 1 FROM asignaciones_telefono a "
        + "                                WHERE a.telefono_id = x.id AND a.fecha_fin IS NULL) "
        + "                    AND NOT (x.responsable IS NOT NULL AND TRIM(x.responsable) <> '' "
        + "                             AND REPLACE(x.responsable, ' ', '') NOT LIKE 'S/ASIGNAR%' "
        + "                             AND REPLACE(x.responsable, ' ', '') NOT LIKE 'SINASIGNAR%')), 0) AS sin_asignar "
        + "FROM telefonos x WHERE x.eliminado = 0";

    private static final String SQL_ESTADO_COMPUTADORAS =
          "SELECT ef.nombre, COUNT(*) FROM equipos x "
        + "JOIN tipos_equipo t ON t.id = x.tipo_equipo_id "
        + "JOIN estados_funcionales ef ON ef.id = x.estado_funcional_id "
        + "WHERE x.eliminado = 0 AND t.nombre IN " + TiposEquipo.SQL_IN + " "
        + "GROUP BY ef.nombre ORDER BY ef.nombre";

    private static final String SQL_ESTADO_DISPOSITIVOS =
          "SELECT ef.nombre, COUNT(*) FROM dispositivos x "
        + "JOIN estados_funcionales ef ON ef.id = x.estado_funcional_id "
        + "WHERE x.eliminado = 0 "
        + "GROUP BY ef.nombre ORDER BY ef.nombre";

    private static final String SQL_TIPO_COMPUTADORAS =
          "SELECT t.nombre, COUNT(*) FROM equipos x "
        + "JOIN tipos_equipo t ON t.id = x.tipo_equipo_id "
        + "WHERE x.eliminado = 0 AND t.nombre IN " + TiposEquipo.SQL_IN + " "
        + "GROUP BY t.nombre ORDER BY t.nombre";

    private static final String SQL_TIPO_DISPOSITIVOS =
          "SELECT t.nombre, COUNT(*) FROM dispositivos x "
        + "JOIN tipos_dispositivo t ON t.id = x.tipo_dispositivo_id "
        + "WHERE x.eliminado = 0 "
        + "GROUP BY t.nombre ORDER BY t.nombre";

    public DashboardDTOResponse obtenerResumen() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            int[] comp = contadores(cn, SQL_COMPUTADORAS);     // total, operativos, garantias, sinAsignar
            int[] disp = contadores(cn, SQL_DISPOSITIVOS);

            int totalTelefonos = 0, telefonosSinAsignar = 0;
            try (PreparedStatement ps = cn.prepareStatement(SQL_TELEFONOS);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    totalTelefonos = rs.getInt("total");
                    telefonosSinAsignar = rs.getInt("sin_asignar");
                }
            }

            Map<String, Integer> porEstado = new LinkedHashMap<>();
            agrupar(cn, SQL_ESTADO_COMPUTADORAS, porEstado);
            agrupar(cn, SQL_ESTADO_DISPOSITIVOS, porEstado);

            Map<String, Integer> porTipo = new LinkedHashMap<>();
            agrupar(cn, SQL_TIPO_COMPUTADORAS, porTipo);
            agrupar(cn, SQL_TIPO_DISPOSITIVOS, porTipo);
            if (totalTelefonos > 0) porTipo.merge("Teléfonos", totalTelefonos, Integer::sum);

                    return new DashboardDTOResponse(
                    comp[0], disp[0], totalTelefonos,
                    comp[1] + disp[1],
                    comp[2] + disp[2] + telefonosSinAsignar,
                    porEstado, porTipo);
        });
    }

    /** {total, operativos, garantias, sinAsignar} de una seccion. */
    private int[] contadores(Connection cn, String sql) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                return new int[] { rs.getInt("total"), rs.getInt("operativos"), rs.getInt("sin_asignar") };
            }
        }
        return new int[3];
    }

    /** Suma al mapa (si el nombre ya existe, acumula: mismo estado o tipo en dos secciones). */
    private void agrupar(Connection cn, String sql, Map<String, Integer> destino) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                destino.merge(rs.getString(1), rs.getInt(2), Integer::sum);
            }
        }
    }
}